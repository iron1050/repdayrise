import { useEffect, useRef, useState } from "react";
import { api } from "../api";
import { Sky } from "../components/Sky";
import { GOOGLE_CLIENT_ID } from "../config";
import { store } from "../store";

interface CredentialResponse { credential: string }

declare global {
  interface Window {
    google?: {
      accounts: {
        id: {
          initialize(options: { client_id: string; callback: (r: CredentialResponse) => void; ux_mode?: "popup"; use_fedcm_for_button?: boolean }): void;
          renderButton(el: HTMLElement, options: Record<string, unknown>): void;
          disableAutoSelect(): void;
        };
      };
    };
  }
}

/** Waits for the Google Identity Services script that index.html loads. */
function whenGoogleReady(): Promise<NonNullable<Window["google"]>> {
  return new Promise((resolve, reject) => {
    const started = Date.now();
    const check = () => {
      if (window.google?.accounts?.id) resolve(window.google);
      else if (Date.now() - started > 15_000) reject(new Error("Google sign-in didn't load. Check your connection or ad blocker."));
      else window.setTimeout(check, 100);
    };
    check();
  });
}

export function SignIn({ error }: { error: string | null }) {
  const button = useRef<HTMLDivElement>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(error);

  useEffect(() => {
    let cancelled = false;
    whenGoogleReady()
      .then((google) => {
        if (cancelled || !button.current) return;
        google.accounts.id.initialize({
          client_id: GOOGLE_CLIENT_ID,
          use_fedcm_for_button: true,
          callback: async ({ credential }) => {
            setBusy(true);
            setMessage(null);
            try {
              const { user } = await api.signIn(credential);
              await store.signedIn(user);
            } catch (e) {
              setMessage((e as Error).message);
              setBusy(false);
            }
          },
        });
        google.accounts.id.renderButton(button.current, {
          type: "standard", theme: "filled_black", size: "large", shape: "pill", text: "continue_with", width: 280,
        });
      })
      .catch((e: Error) => !cancelled && setMessage(e.message));
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <main className="signin">
      <Sky progress={0.62} className="signin-sky" hillFraction={0.3} />
      <section className="signin-card">
        <h1 className="wordmark">Dayrise</h1>
        <p className="signin-lead">Your habits, on any screen. Every one you finish raises the sun.</p>
        <div className="gsi" ref={button} hidden={busy} />
        {busy && <p className="muted">Signing you in…</p>}
        {message && <p className="error" role="alert">{message}</p>}
        <p className="fine">
          Use the Google account you signed in with on your phone to see the same habits. Turn on sync in the app under
          Settings → Account.
        </p>
      </section>
    </main>
  );
}
