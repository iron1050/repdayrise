import { useEffect, useState } from "react";
import { Sidebar, TabBar } from "./components/Sidebar";
import { Sky } from "./components/Sky";
import { Kbd, Modal } from "./components/ui";
import { isTyping } from "./daystate";
import { closeHabit, goPage, openEditor, useRoute } from "./router";
import { store, useStore } from "./store";
import { EditHabit } from "./views/EditHabit";
import { Inspector } from "./views/Inspector";
import { Progress } from "./views/Progress";
import { Settings } from "./views/Settings";
import { SignIn } from "./views/SignIn";
import { Today } from "./views/Today";

const SHORTCUTS: Array<[string[], string]> = [
  [["N"], "New habit"],
  [["1"], "Today"],
  [["2"], "Progress"],
  [["3"], "Settings"],
  [["←", "→"], "Previous or next day"],
  [["T"], "Back to today"],
  [["↑", "↓"], "Move between habits"],
  [["Space"], "Check off the selected habit"],
  [["+", "−"], "Add to or take from a count or timer"],
  [["Enter"], "Open the selected habit"],
  [["E"], "Edit the open habit"],
  [["Esc"], "Close the panel"],
  [["?"], "These shortcuts"],
];

export function App() {
  const s = useStore();
  const route = useRoute();
  const [help, setHelp] = useState(false);

  useEffect(() => {
    void store.start();
  }, []);

  useEffect(() => {
    if (s.status !== "ready") return;
    const onKey = (e: KeyboardEvent) => {
      if (isTyping(e)) return;
      if (e.key === "n" || e.key === "N") openEditor();
      else if (e.key === "1") goPage("today");
      else if (e.key === "2") goPage("progress");
      else if (e.key === "3") goPage("settings");
      else if (e.key === "?") setHelp(true);
      else if (e.key === "Escape" && route.habit) closeHabit();
      else return;
      e.preventDefault();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [s.status, route.habit]);

  if (s.status === "loading") {
    return (
      <main className="splash" aria-busy="true">
        <Sky progress={0.35} className="splash-sky" hillFraction={0.3} />
        <span className="wordmark">Dayrise</span>
      </main>
    );
  }
  if (s.status === "unreachable") {
    return (
      <main className="splash" role="alert">
        <Sky progress={0.2} className="splash-sky" hillFraction={0.3} />
        <section className="signin-card">
          <h1 className="wordmark">Dayrise</h1>
          <p className="signin-lead">Couldn't reach Dayrise just now.</p>
          <p className="fine">{s.error} Trying again on its own every few seconds.</p>
          <button className="btn primary" onClick={() => void store.retry()}>Try again</button>
        </section>
      </main>
    );
  }
  if (s.status === "signedOut") return <SignIn error={s.error} />;

  return (
    <div className={`shell ${route.habit ? "with-panel" : ""}`}>
      <Sidebar page={route.page} />
      <main className="main">
        {route.page === "today" && <Today openHabit={route.habit} />}
        {route.page === "progress" && <Progress />}
        {route.page === "settings" && <Settings />}
      </main>
      {route.habit && (
        <>
          <div className="panel-scrim" onClick={closeHabit} />
          <Inspector key={route.habit} uid={route.habit} />
        </>
      )}
      <TabBar page={route.page} />
      {route.editor && <EditHabit key={route.editor.uid ?? "new"} uid={route.editor.uid} />}
      {help && (
        <Modal title="Keyboard shortcuts" onClose={() => setHelp(false)} className="help">
          <dl className="shortcuts">
            {SHORTCUTS.map(([keys, what]) => (
              <div key={what}>
                <dt>{keys.map((k) => <Kbd key={k}>{k}</Kbd>)}</dt>
                <dd>{what}</dd>
              </div>
            ))}
          </dl>
          <div className="modal-actions">
            <button className="btn" onClick={() => setHelp(false)}>Done</button>
          </div>
        </Modal>
      )}
    </div>
  );
}
