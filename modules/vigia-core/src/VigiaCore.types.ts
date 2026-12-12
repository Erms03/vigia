export type NetState = 'CHECKING' | 'ONLINE' | 'NO_INTERNET' | 'NO_NETWORK';
export type Mode = 'PERSONAL' | 'STATION';
export type Sensitivity = 'FAST' | 'NORMAL' | 'TOLERANT';
export type IncidentKind = 'internet.lost' | 'network.lost';

export type VigiaSettings = {
  armed: boolean;
  mode: Mode;
  /** En modo personal: sonar también si se pierde el Wi-Fi. */
  alarmOnNetworkLoss: boolean;
  /** Activado por "Salgo de casa": se rearma solo al volver internet. */
  rearmOnReconnect: boolean;
  /** Qué tan rápido se declara la caída. */
  sensitivity: Sensitivity;
};

/** Último chequeo de conexión (el "latido"). */
export type Probe = {
  at: number;
  ok: boolean;
  latencyMs: number | null;
  /** Cada cuánto se chequea con internet OK. */
  intervalMs: number;
  /** Peor caso desde el corte hasta que suena la alarma. */
  worstCaseMs: number;
};

export type Incident = {
  startedAt: number;
  kind: IncidentKind;
  acknowledged: boolean;
};

export type AlarmState = {
  ringing: boolean;
  testing: boolean;
  snoozedUntil: number;
  incident: Incident | null;
};

export type IncidentRecord = {
  startedAt: number;
  endedAt: number;
  kind: IncidentKind;
  acknowledged: boolean;
};

export type Permissions = {
  notifications: boolean;
  fullScreen: boolean;
  battery: boolean;
};

export type VigiaState = {
  net: NetState;
  settings: VigiaSettings;
  alarm: AlarmState;
  history: IncidentRecord[];
  probe: Probe;
  permissions: Permissions;
};

export type VigiaCoreModuleEvents = {
  onStateChange: (state: VigiaState) => void;
};
