import { useEffect, useRef, useState } from 'react';
import { Loader2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { authApi } from '@/api/authApi';

interface GoogleCredentialResponse {
  credential?: string;
}

interface GoogleIdentityApi {
  accounts?: {
    id?: {
      initialize: (config: {
        client_id: string;
        callback: (response: GoogleCredentialResponse) => void;
        auto_select?: boolean;
      }) => void;
      renderButton: (
        parent: HTMLElement,
        options: {
          theme?: 'outline' | 'filled_blue' | 'filled_black';
          size?: 'large' | 'medium' | 'small';
          type?: 'standard' | 'icon';
          text?: 'signin_with' | 'signup_with' | 'continue_with' | 'signin';
          shape?: 'rectangular' | 'pill';
          width?: number;
        },
      ) => void;
    };
  };
}

declare global {
  interface Window {
    google?: GoogleIdentityApi;
  }
}

interface GoogleSignInButtonProps {
  onCredential: (idToken: string) => Promise<void>;
  disabled?: boolean;
  label?: string;
}

const GIS_SCRIPT_ID = 'google-identity-services-sdk';
const GIS_SCRIPT_SRC = 'https://accounts.google.com/gsi/client';

function loadGoogleIdentityScript(): Promise<void> {
  return new Promise((resolve, reject) => {
    if (window.google?.accounts?.id) {
      resolve();
      return;
    }
    const existing = document.getElementById(GIS_SCRIPT_ID) as HTMLScriptElement | null;
    if (existing) {
      existing.addEventListener('load', () => resolve(), { once: true });
      existing.addEventListener('error', () => reject(new Error('Failed to load Google Sign-In SDK.')), {
        once: true,
      });
      return;
    }
    const script = document.createElement('script');
    script.id = GIS_SCRIPT_ID;
    script.src = GIS_SCRIPT_SRC;
    script.async = true;
    script.defer = true;
    script.onload = () => resolve();
    script.onerror = () => reject(new Error('Failed to load Google Sign-In SDK.'));
    document.head.appendChild(script);
  });
}

function GoogleLogoSvg() {
  return (
    <svg className="h-4 w-4 shrink-0" viewBox="0 0 24 24" aria-hidden="true">
      <path
        fill="#4285F4"
        d="M23.49 12.27c0-.79-.07-1.55-.2-2.27H12v4.3h6.45a5.52 5.52 0 0 1-2.39 3.62v3h3.87c2.26-2.08 3.56-5.15 3.56-8.65z"
      />
      <path
        fill="#34A853"
        d="M12 24c3.24 0 5.95-1.07 7.93-2.91l-3.87-3c-1.07.72-2.45 1.15-4.06 1.15-3.12 0-5.77-2.11-6.72-4.95H1.28v3.1A12 12 0 0 0 12 24z"
      />
      <path
        fill="#FBBC05"
        d="M5.28 14.29A7.18 7.18 0 0 1 4.9 12c0-.79.14-1.56.38-2.29v-3.1H1.28a12 12 0 0 0 0 10.78l4-3.1z"
      />
      <path
        fill="#EA4335"
        d="M12 4.76c1.76 0 3.34.61 4.58 1.8l3.44-3.44C17.94 1.19 15.23 0 12 0 7.31 0 3.25 2.69 1.28 6.61l4 3.1C6.23 6.87 8.88 4.76 12 4.76z"
      />
    </svg>
  );
}

/**
 * Renders Google Identity Services sign-in button when {@code GOOGLE_CLIENT_ID} is configured
 * on the backend, or a clean fallback button with setup guidance when unconfigured.
 */
export function GoogleSignInButton({
  onCredential,
  disabled = false,
  label = 'Continue with Google',
}: GoogleSignInButtonProps) {
  const buttonHostRef = useRef<HTMLDivElement | null>(null);
  const callbackRef = useRef(onCredential);
  callbackRef.current = onCredential;

  const [googleClientId, setGoogleClientId] = useState<string | null>(null);
  const [sdkReady, setSdkReady] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    let active = true;
    authApi
      .getAuthConfig()
      .then((cfg) => {
        if (!active) return;
        if (cfg.googleEnabled && cfg.googleClientId) {
          setGoogleClientId(cfg.googleClientId);
        }
      })
      .catch(() => {
        // Degrade silently to unconfigured fallback button if config endpoint fails.
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!googleClientId || !buttonHostRef.current) return;
    let active = true;

    loadGoogleIdentityScript()
      .then(() => {
        if (!active || !buttonHostRef.current || !window.google?.accounts?.id) return;
        window.google.accounts.id.initialize({
          client_id: googleClientId,
          callback: async (response) => {
            if (!response.credential) {
              toast.error('Google sign-in did not return a credential.');
              return;
            }
            setSubmitting(true);
            try {
              await callbackRef.current(response.credential);
            } finally {
              if (active) setSubmitting(false);
            }
          },
        });
        buttonHostRef.current.innerHTML = '';
        const hostWidth = Math.min(384, Math.max(260, buttonHostRef.current.clientWidth || 360));
        window.google.accounts.id.renderButton(buttonHostRef.current, {
          theme: 'outline',
          size: 'large',
          type: 'standard',
          text: 'continue_with',
          shape: 'rectangular',
          width: hostWidth,
        });
        setSdkReady(true);
      })
      .catch(() => {
        if (active) setSdkReady(false);
      });

    return () => {
      active = false;
    };
  }, [googleClientId]);

  if (googleClientId) {
    return (
      <div className="relative w-full">
        {submitting && (
          <div className="mb-2 flex items-center justify-center gap-2 text-xs font-medium text-brand-700">
            <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
            <span>Signing in with Google...</span>
          </div>
        )}
        <div
          ref={buttonHostRef}
          className={`flex min-h-[42px] w-full items-center justify-center ${
            disabled || submitting ? 'pointer-events-none opacity-60' : ''
          }`}
        />
        {!sdkReady && (
          <button
            type="button"
            disabled
            className="btn-secondary w-full justify-center py-2.5 text-sm font-semibold"
          >
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            <span>Loading Google Sign-In...</span>
          </button>
        )}
      </div>
    );
  }

  return (
    <button
      type="button"
      disabled={disabled}
      onClick={() =>
        toast('Google Sign-In requires setting GOOGLE_CLIENT_ID in your .env file.', {
          icon: 'ℹ️',
        })
      }
      className="flex w-full items-center justify-center gap-2.5 rounded-lg border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 shadow-sm transition-colors hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-brand-500 disabled:cursor-not-allowed disabled:opacity-60"
    >
      <GoogleLogoSvg />
      <span>{label}</span>
    </button>
  );
}
