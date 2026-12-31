import { useT } from "../lib/i18n";
import { store, useStore } from "../lib/store";

export function HudControls({ compact = false }: { compact?: boolean }) {
  const t = useT();
  const show = useStore((st) => st.showHud);
  const transparency = useStore((st) => st.hudTransparency);
  return (
    <>
      <label className={compact ? "uu-sp-toggle" : "dd-item toggle"}>
        <span>{t("uu.hudOverlay")}</span>
        <input type="checkbox" className="switch" checked={show}
          onChange={(e) => store.setShowHud(e.target.checked)} />
      </label>
      <label className="hud-transparency">
        <span>{t("uu.transparency")}</span>
        <input type="range" min={0} max={100} step={5} value={transparency} disabled={!show}
          aria-valuetext={transparency + "%"} onChange={(e) => store.setHudTransparency(e.target.valueAsNumber)} />
        <span>{transparency}%</span>
      </label>
    </>
  );
}
