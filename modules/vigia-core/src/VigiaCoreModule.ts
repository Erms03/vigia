import { NativeModule, requireNativeModule } from 'expo';

import { Mode, Sensitivity, VigiaCoreModuleEvents, VigiaState } from './VigiaCore.types';

declare class VigiaCoreModule extends NativeModule<VigiaCoreModuleEvents> {
  getState(): VigiaState;
  /** Arranca el servicio en primer plano que vigila la conexión. */
  start(): void;

  setArmed(armed: boolean): void;
  leaveHome(): void;
  setMode(mode: Mode): void;
  setAlarmOnNetworkLoss(enabled: boolean): void;
  setSensitivity(sensitivity: Sensitivity): void;

  acknowledge(): void;
  snooze(minutes: number): void;
  cancelSnooze(): void;
  testAlarm(): void;

  requestNotificationPermission(): void;
  openFullScreenSettings(): void;
  requestIgnoreBatteryOptimizations(): void;
}

export default requireNativeModule<VigiaCoreModule>('VigiaCore');
