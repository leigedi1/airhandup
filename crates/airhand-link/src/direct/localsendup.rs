//! Separate endpoint for authenticated account peers. Never attach a desktop
//! session or relay file data. Each QUIC stream carries an opaque TLS socket.
use super::{Punch, canonical, tls, usable_ip};
use crate::{LinkConfig, net::connect_signal};
use airhand_proto::Role;
use anyhow::{Context, Result, ensure};
use quinn::{Connection, Endpoint};
use serde::{Deserialize, Serialize};
use std::{net::SocketAddr, sync::Arc, time::Duration};
use tokio::{
    net::{TcpListener, TcpStream},
    task::JoinSet,
    time::{sleep, timeout},
};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Offer {
    pub cert: [u8; 32],
    pub addr: SocketAddr,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub alternate: Option<SocketAddr>,
    pub name: String,
    pub fingerprint: String,
}
impl Offer {
    /// Untrusted account response. Local paths are handled by LocalSend itself.
    fn public_endpoint(addr: SocketAddr) -> bool {
        if canonical(addr) != addr {
            return false;
        }
        let ip = addr.ip();
        let public = match ip {
            std::net::IpAddr::V4(v) => {
                let [a, b, _, _] = v.octets();
                !v.is_private()
                    && !v.is_link_local()
                    && !v.is_documentation()
                    && a != 0
                    && a < 224
                    && !(a == 100 && (64..=127).contains(&b))
                    && !(a == 198 && (18..=19).contains(&b))
            }
            std::net::IpAddr::V6(v) => {
                v.segments()[0] & 0xe000 == 0x2000 && v.segments()[..2] != [0x2001, 0xdb8]
            }
        };
        usable_ip(ip) && !ip.is_loopback() && public && addr.port() >= 1024
    }
    pub fn valid(&self) -> bool {
        Self::public_endpoint(self.addr)
            && self
                .alternate
                .is_none_or(|a| a.is_ipv4() != self.addr.is_ipv4() && Self::public_endpoint(a))
            && !self.name.trim().is_empty()
            && self.name.chars().count() <= 64
            && !self.name.chars().any(char::is_control)
            && self.fingerprint.len() == 64
            && self
                .fingerprint
                .bytes()
                .all(|b| b.is_ascii_hexdigit() && !b.is_ascii_lowercase())
    }
}

pub struct Hub {
    pub offer: Offer,
    endpoint: Endpoint,
    punch: Punch,
    cert: tls::Cert,
    port: u16,
}
fn transport() -> Arc<quinn::TransportConfig> {
    let mut t = tls::transport();
    // Keep file buffers bounded independently of desktop video traffic.
    t.max_concurrent_bidi_streams(8u32.into());
    t.stream_receive_window((4 * 1024 * 1024u32).into());
    t.receive_window((16 * 1024 * 1024u32).into());
    t.send_window(16 * 1024 * 1024);
    t.datagram_receive_buffer_size(None);
    t.datagram_send_buffer_size(0);
    t.keep_alive_interval(Some(Duration::from_secs(3)));
    t.max_concurrent_uni_streams(0u32.into());
    Arc::new(t)
}
impl Hub {
    pub async fn open(
        cfg: &LinkConfig,
        name: String,
        fingerprint: String,
        port: u16,
    ) -> Result<Self> {
        let signal = connect_signal(cfg, Role::Observe, None)
            .await
            .map_err(|_| anyhow::anyhow!("relay unavailable"))?;
        let addr = canonical(signal.observed.context("no relay observation")?);
        // Publish only relay-observed public mappings, never local interface addresses.
        let other = signal.punch.mapped(&signal.endpoint).await.map(canonical);
        let mut addresses = [Some(addr), other]
            .into_iter()
            .flatten()
            .filter(|a| Offer::public_endpoint(*a));
        let mut addr = addresses.next().context("no public mapping")?;
        let mut alternate = addresses.next().filter(|a| a.is_ipv4() != addr.is_ipv4());
        // Keep the v1 primary usable on IPv4-only installations.
        if let Some(v4) = alternate.filter(SocketAddr::is_ipv4) {
            alternate = Some(addr);
            addr = v4;
        }
        let cert = tls::Cert::generate()?;
        let mut server = tls::server_config(&cert)?;
        server.transport_config(transport());
        signal.endpoint.set_server_config(Some(server));
        let offer = Offer {
            cert: cert.fingerprint,
            addr,
            alternate,
            name,
            fingerprint,
        };
        Ok(Self {
            offer,
            endpoint: signal.endpoint,
            punch: signal.punch,
            cert,
            port,
        })
    }
    pub async fn accept(&self) -> Result<Connection> {
        let incoming = self.endpoint.accept().await.context("endpoint closed")?;
        Ok(timeout(Duration::from_secs(4), incoming).await??)
    }
    pub fn identity(conn: &Connection) -> Option<[u8; 32]> {
        tls::peer_fingerprint(conn)
    }
    pub fn port(&self) -> u16 {
        self.port
    }
    pub async fn punch(&self, peer: Offer) -> Result<Connection> {
        ensure!(peer.valid() && self.offer.cert != peer.cert);
        let mut config = tls::client_config(&self.cert, peer.cert)?;
        config.transport_config(transport());
        let candidates = super::usable(
            &[peer.addr]
                .into_iter()
                .chain(peer.alternate)
                .collect::<Vec<_>>(),
            &self.endpoint,
        );
        ensure!(!candidates.is_empty());
        let shots = async {
            for _ in 0..20 {
                for &addr in &candidates {
                    self.punch.send(addr, None);
                }
                sleep(Duration::from_millis(200)).await;
            }
        };
        let dial = async {
            if self.offer.cert < peer.cert {
                return dial_candidates(&self.endpoint, config, &candidates, peer.cert).await;
            }
            std::future::pending().await
        };
        tokio::select! {_ = shots=>anyhow::bail!("punch timeout"), result=dial=>result}
    }
}
async fn dial_candidates(
    endpoint: &Endpoint,
    config: quinn::ClientConfig,
    candidates: &[SocketAddr],
    cert: [u8; 32],
) -> Result<Connection> {
    // Only one dialer. Budget time for the alternate family even if the
    // first route silently drops packets. Keep punching on both.
    let budget = Duration::from_millis(if candidates.len() > 1 { 1850 } else { 3900 });
    for &addr in candidates {
        if let Ok(connecting) = endpoint.connect_with(config.clone(), addr, tls::SERVER_NAME)
            && let Ok(Ok(c)) = timeout(budget, connecting).await
        {
            ensure!(Hub::identity(&c) == Some(cert));
            return Ok(c);
        }
    }
    anyhow::bail!("no direct route")
}

impl Drop for Hub {
    fn drop(&mut self) {
        self.endpoint.close(0u32.into(), b"offline");
    }
}

async fn checked(
    tcp: TcpStream,
    verify: impl FnOnce(&TcpStream) -> bool + Send + 'static,
) -> Result<TcpStream> {
    let (tcp, ok) = tokio::task::spawn_blocking(move || {
        let ok = verify(&tcp);
        (tcp, ok)
    })
    .await?;
    ensure!(ok, "local socket owner changed");
    tcp.set_nodelay(true)?;
    Ok(tcp)
}

async fn splice(
    mut tcp: TcpStream,
    (tx, rx): (quinn::SendStream, quinn::RecvStream),
) -> Result<()> {
    // Backpressure and half-close in both directions. No file-sized allocations.
    let mut quic = tokio::io::join(rx, tx);
    tokio::io::copy_bidirectional_with_sizes(&mut tcp, &mut quic, 64 * 1024, 64 * 1024).await?;
    Ok(())
}

/// The authenticated local receiver chooses the port, never the peer. Keep an
/// independent limit per direction so simultaneous uploads cannot deadlock.
pub async fn forward(
    conn: Connection,
    listener: TcpListener,
    port: u16,
    verify: impl Fn(&TcpStream) -> bool + Copy + Send + 'static,
) -> Result<()> {
    let mut outgoing = JoinSet::<Result<()>>::new();
    let mut incoming = JoinSet::<Result<()>>::new();
    loop {
        tokio::select! {
            item = listener.accept(), if outgoing.len() < 8 => {
                let (tcp,_) = item?;
                let c = conn.clone();
                outgoing.spawn(async move {
                    let tcp = checked(tcp,verify).await?;
                    splice(tcp, timeout(Duration::from_secs(8),c.open_bi()).await??).await
                });
            }
            item = conn.accept_bi(), if incoming.len() < 8 => {
                let streams = item?;
                incoming.spawn(async move {
                    let target = SocketAddr::from(([127,0,0,1],port));
                    let tcp = timeout(Duration::from_secs(3), TcpStream::connect(target)).await??;
                    splice(checked(tcp,verify).await?,streams).await
                });
            }
            _ = outgoing.join_next(), if !outgoing.is_empty() => {}
            _ = incoming.join_next(), if !incoming.is_empty() => {}
            _ = conn.closed() => return Ok(()),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    #[test]
    fn validate_public_peers_before_dialing() {
        let mut peer = Offer {
            name: "PC".into(),
            addr: "8.8.8.8:40311".parse().unwrap(),
            alternate: None,
            cert: [1; 32],
            fingerprint: "A".repeat(64),
        };
        assert!(peer.valid());
        peer.alternate = Some("[2606:4700:4700::1111]:54321".parse().unwrap());
        assert!(peer.valid());
        for a in [
            "[::1]:4433",
            "8.8.4.4:4433",
            "[fe80::1]:5566",
            "[2606:4700:4700::1111]:443",
        ] {
            peer.alternate = Some(a.parse().unwrap());
            assert!(!peer.valid());
        }
        peer.alternate = None;
        for addr in [
            "[::1]:4433",
            "[::ffff:127.0.0.1]:5555",
            "192.168.1.5:53317",
            "8.8.8.8:22",
            "100.72.1.9:5050",
            "[fe80::1]:10000",
        ] {
            peer.addr = addr.parse().unwrap();
            assert!(!peer.valid());
        }
    }

    #[tokio::test]
    async fn falls_back_to_ipv6_when_ipv4_drops_packets() {
        let sink = tokio::net::UdpSocket::bind("127.0.0.1:0").await.unwrap();
        let left = Endpoint::client("[::]:0".parse().unwrap()).unwrap();
        let a = tls::Cert::generate().unwrap();
        let b = tls::Cert::generate().unwrap();
        let srv = tls::server_config(&b).unwrap();
        let right = Endpoint::server(srv, "[::1]:0".parse().unwrap()).unwrap();
        let cfg = tls::client_config(&a, b.fingerprint).unwrap();
        let routes = [sink.local_addr().unwrap(), right.local_addr().unwrap()];
        let (out, incoming) = timeout(Duration::from_secs(5), async {
            tokio::join!(dial_candidates(&left, cfg, &routes, b.fingerprint), async {
                right.accept().await.unwrap().await
            })
        })
        .await
        .unwrap();
        let (out, incoming) = (out.unwrap(), incoming.unwrap());
        assert!(out.remote_address().is_ipv6());
        assert_eq!(Hub::identity(&incoming), Some(a.fingerprint));
    }

    #[tokio::test]
    async fn direct_transfer_both_ways() {
        let mut left = Endpoint::client("127.0.0.1:0".parse().unwrap()).unwrap();
        let a = tls::Cert::generate().unwrap();
        let b = tls::Cert::generate().unwrap();
        let mut srv = tls::server_config(&b).unwrap();
        srv.transport_config(transport());
        let right = Endpoint::server(srv, "127.0.0.1:0".parse().unwrap()).unwrap();
        let mut cl = tls::client_config(&a, b.fingerprint).unwrap();
        cl.transport_config(transport());
        left.set_default_client_config(cl);
        let (x, y) = tokio::join!(
            left.connect(right.local_addr().unwrap(), tls::SERVER_NAME)
                .unwrap(),
            async { right.accept().await.unwrap().await }
        );
        let (x, y) = (x.unwrap(), y.unwrap());
        assert_eq!(Hub::identity(&y), Some(a.fingerprint));
        let bind = || TcpListener::bind("127.0.0.1:0");
        let (l1, l2, d1, d2) = (
            bind().await.unwrap(),
            bind().await.unwrap(),
            bind().await.unwrap(),
            bind().await.unwrap(),
        );
        let (p1, p2) = (l1.local_addr().unwrap(), l2.local_addr().unwrap());
        let _left = tokio::spawn(forward(x, l1, d1.local_addr().unwrap().port(), |_| true));
        let _right = tokio::spawn(forward(y, l2, d2.local_addr().unwrap().port(), |_| true));
        for (addr, target) in [(p1, d2), (p2, d1)] {
            timeout(Duration::from_secs(5), async {
                let mut client = TcpStream::connect(addr).await.unwrap();
                let bytes = vec![17u8; 1024 * 1024];
                let expected = bytes.clone();
                let send = tokio::spawn(async move {
                    client.write_all(&bytes).await.unwrap();
                    client.shutdown().await.unwrap();
                    let mut ack = Vec::new();
                    client.read_to_end(&mut ack).await.unwrap();
                    assert_eq!(ack, b"received");
                });
                let (mut peer, _) = target.accept().await.unwrap();
                let mut data = Vec::new();
                peer.read_to_end(&mut data).await.unwrap();
                peer.write_all(b"received").await.unwrap();
                peer.shutdown().await.unwrap();
                send.await.unwrap();
                assert_eq!(data, expected);
            })
            .await
            .unwrap();
        }
    }
}
