import { useEffect } from "react";
import { Sky } from "./components/Sky";
import { useRoute } from "./router";
import { store, useStore } from "./store";
import { EditHabit } from "./views/EditHabit";
import { HabitDetail } from "./views/HabitDetail";
import { Settings } from "./views/Settings";
import { SignIn } from "./views/SignIn";
import { Today } from "./views/Today";

export function App() {
  const s = useStore();
  const [section, id] = useRoute();

  useEffect(() => {
    void store.start();
  }, []);

  if (s.status === "loading") {
    return (
      <main className="splash" aria-busy="true">
        <Sky progress={0.35} className="splash-sky" hillFraction={0.3} />
        <span className="wordmark">Dayrise</span>
      </main>
    );
  }
  if (s.status === "signedOut") return <SignIn error={s.error} />;
  if (section === "habit" && id) return <HabitDetail key={id} uid={id} />;
  if (section === "new") return <EditHabit key="new" />;
  if (section === "edit" && id) return <EditHabit key={id} uid={id} />;
  if (section === "settings") return <Settings />;
  return <Today />;
}
