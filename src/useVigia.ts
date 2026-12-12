import { useEffect, useState } from 'react';
import { AppState } from 'react-native';

import Vigia, { VigiaState } from '../modules/vigia-core';

/**
 * Estado del motor nativo. Se actualiza por eventos (onStateChange) y además
 * cada vez que la app vuelve al frente, para refrescar los permisos.
 */
export function useVigia(): VigiaState {
  const [state, setState] = useState<VigiaState>(() => Vigia.getState());

  useEffect(() => {
    Vigia.start();
    const sub = Vigia.addListener('onStateChange', setState);
    const appState = AppState.addEventListener('change', (s) => {
      if (s === 'active') setState(Vigia.getState());
    });
    return () => {
      sub.remove();
      appState.remove();
    };
  }, []);

  // Refresca el texto de "Pospuesto hasta…" cuando vence.
  useEffect(() => {
    const remaining = state.alarm.snoozedUntil - Date.now();
    if (remaining <= 0) return;
    const t = setTimeout(() => setState(Vigia.getState()), remaining + 500);
    return () => clearTimeout(t);
  }, [state.alarm.snoozedUntil]);

  return state;
}
