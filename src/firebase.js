/* Firebase-Start: Auth + Firestore mit Offline-Cache */
import { initializeApp } from 'firebase/app';
import { getAuth } from 'firebase/auth';
import {
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager
} from 'firebase/firestore';
import { firebaseConfig } from './config.js';

/* Start bei schlechtem Empfang: Anmeldeprüfung höchstens 4 s abwarten, danach mit gespeicherter Anmeldung weiter */
const realFetch = window.fetch;
window.fetch = (input, init) => {
  const url = String((input && input.url) || input);
  if (!/^https:\/\/(identitytoolkit|securetoken)\.googleapis\.com\//.test(url) || (init && init.signal)) return realFetch.call(window, input, init);
  return realFetch.call(window, input, { ...init, signal: AbortSignal.timeout(4000) });
};

export const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
const restore = () => { window.fetch = realFetch; };
if (auth.authStateReady) auth.authStateReady().then(restore, restore); else restore();
export const db = initializeFirestore(app, {
  localCache: persistentLocalCache({ tabManager: persistentMultipleTabManager() })
});
