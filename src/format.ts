import { IncidentKind, NetState } from '../modules/vigia-core';

export const netLabel: Record<NetState, string> = {
  CHECKING: 'Revisando…',
  ONLINE: 'Internet OK',
  NO_INTERNET: 'Wi-Fi sin internet',
  NO_NETWORK: 'Sin red',
};

export const kindLabel = (kind: IncidentKind) => (kind === 'network.lost' ? 'Sin red' : 'Sin internet');

export function duration(ms: number): string {
  const min = Math.floor(ms / 60_000);
  if (min < 1) return `${Math.floor(ms / 1000)} s`;
  if (min < 60) return `${min} min`;
  return `${Math.floor(min / 60)} h ${min % 60} min`;
}

export const time = (ms: number) =>
  new Date(ms).toLocaleTimeString('es', { hour: '2-digit', minute: '2-digit' });

export const dateTime = (ms: number) =>
  new Date(ms).toLocaleString('es', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
