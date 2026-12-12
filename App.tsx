import Ionicons from '@expo/vector-icons/Ionicons';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import { ComponentProps, ReactNode, useEffect, useRef, useState } from 'react';
import { Animated, Easing, LayoutAnimation, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import Vigia, { Sensitivity, VigiaState } from './modules/vigia-core';
import { dateTime, duration, kindLabel, time } from './src/format';
import { alpha, colors, radius, space, type } from './src/theme';
import { FadeIn } from './src/ui/FadeIn';
import { Segmented } from './src/ui/Segmented';
import { StatusOrb } from './src/ui/StatusOrb';
import { Toggle } from './src/ui/Toggle';
import { useVigia } from './src/useVigia';

SplashScreen.setOptions({ duration: 400, fade: true });

type IconName = ComponentProps<typeof Ionicons>['name'];

export default function App() {
  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      <SafeAreaView style={styles.root} edges={['top', 'left', 'right']}>
        <MainScreen />
      </SafeAreaView>
    </SafeAreaProvider>
  );
}

function MainScreen() {
  const state = useVigia();
  const { settings, alarm, history, permissions } = state;
  const personal = settings.mode === 'PERSONAL';
  const snoozed = alarm.snoozedUntil > Date.now();

  return (
    <ScrollView contentContainerStyle={styles.content} showsVerticalScrollIndicator={false}>
      <FadeIn style={styles.header}>
        <Text style={styles.brand}>Vigía</Text>
        <ArmedPill armed={settings.armed} />
      </FadeIn>

      <FadeIn delay={60}>
        <Hero state={state} />
      </FadeIn>

      {alarm.ringing && <AlarmCard canSnooze={personal && !alarm.testing} />}

      {snoozed && !alarm.ringing && (
        <FadeIn>
          <Banner
            icon="moon"
            color={colors.idle}
            text={`Pospuesto hasta las ${time(alarm.snoozedUntil)}`}
            action="Quitar"
            onAction={() => Vigia.cancelSnooze()}
          />
        </FadeIn>
      )}

      <FadeIn delay={120}>
        <Card>
          <Row>
            <IconBadge icon={settings.armed ? 'shield-checkmark' : 'shield-outline'} color={settings.armed ? colors.safe : colors.faint} />
            <View style={{ flex: 1 }}>
              <Text style={styles.title}>Vigilancia</Text>
              <Text style={styles.small}>
                {settings.armed
                  ? 'Sonará si se cae la conexión.'
                  : settings.rearmOnReconnect
                    ? 'Se arma sola cuando vuelvas a casa.'
                    : 'No sonará hasta que la armes.'}
              </Text>
            </View>
            <Toggle value={settings.armed} onChange={(v) => Vigia.setArmed(v)} />
          </Row>
          {personal && settings.armed && (
            <GhostButton icon="walk-outline" label="Salgo de casa" hint="se rearma al volver" onPress={() => Vigia.leaveHome()} />
          )}
        </Card>
      </FadeIn>

      <FadeIn delay={180}>
        <Card>
          <Text style={styles.label}>Modo de este teléfono</Text>
          <Segmented
            options={[
              { value: 'PERSONAL', label: 'Personal' },
              { value: 'STATION', label: 'Estación' },
            ]}
            value={settings.mode}
            onChange={(m) => Vigia.setMode(m)}
          />
          <Text style={styles.small}>
            {personal
              ? 'Suena cuando hay Wi-Fi pero no hay internet, así no suena al salir de casa.'
              : 'Suena ante cualquier caída, también si se apaga el router. Para un teléfono que se queda en casa, enchufado.'}
          </Text>
          {personal && (
            <Row>
              <Text style={[styles.body, { flex: 1 }]}>Sonar también si se pierde el Wi-Fi</Text>
              <Toggle value={settings.alarmOnNetworkLoss} onChange={(v) => Vigia.setAlarmOnNetworkLoss(v)} color={colors.warn} />
            </Row>
          )}
        </Card>
      </FadeIn>

      <FadeIn delay={240}>
        <Card>
          <Text style={styles.label}>Sensibilidad</Text>
          <Segmented
            options={[
              { value: 'FAST', label: 'Rápida' },
              { value: 'NORMAL', label: 'Normal' },
              { value: 'TOLERANT', label: 'Tolerante' },
            ]}
            value={settings.sensitivity}
            onChange={(s) => Vigia.setSensitivity(s)}
            accent={sensitivityColor[settings.sensitivity]}
          />
          <Text style={styles.small}>
            Suena como máximo <Text style={{ color: colors.text, fontWeight: '700' }}>{Math.round(state.probe.worstCaseMs / 1000)} s</Text>{' '}
            después del corte. {sensitivityHint[settings.sensitivity]}
          </Text>
        </Card>
      </FadeIn>

      <FadeIn delay={300}>
        <Permissions permissions={permissions} />
      </FadeIn>

      <FadeIn delay={360}>
        <History history={history} />
      </FadeIn>
    </ScrollView>
  );
}

// ---- Estado principal -------------------------------------------------------

function useStatus(state: VigiaState): { color: string; icon: IconName; title: string; subtitle: string; urgent: boolean } {
  const { net, settings, alarm, probe } = state;
  if (alarm.ringing) return { color: colors.danger, icon: 'warning', title: '¡Alarma!', subtitle: 'Se perdió la conexión', urgent: true };
  if (!settings.armed)
    return { color: colors.faint, icon: 'shield-outline', title: 'Desarmado', subtitle: 'La vigilancia está en pausa', urgent: false };
  switch (net) {
    case 'ONLINE':
      return {
        color: colors.safe,
        icon: 'shield-checkmark',
        title: 'Protegido',
        subtitle: probe.latencyMs != null ? `Internet OK · ${Math.round(probe.latencyMs)} ms` : 'Internet OK',
        urgent: false,
      };
    case 'NO_INTERNET':
      return { color: colors.danger, icon: 'cloud-offline', title: 'Sin internet', subtitle: 'Hay Wi-Fi pero no hay salida', urgent: false };
    case 'NO_NETWORK':
      return { color: colors.warn, icon: 'wifi', title: 'Sin red', subtitle: 'No hay Wi-Fi', urgent: false };
    default:
      return { color: colors.idle, icon: 'pulse', title: 'Revisando…', subtitle: 'Comprobando la conexión', urgent: false };
  }
}

function Hero({ state }: { state: VigiaState }) {
  const s = useStatus(state);
  const { probe } = state;

  return (
    <View style={styles.hero}>
      <StatusOrb color={s.color} icon={s.icon} urgent={s.urgent} beat={probe.at} />
      <Text style={[styles.heroTitle, { color: s.color }]}>{s.title}</Text>
      <Text style={styles.heroSubtitle}>{s.subtitle}</Text>
      <View style={styles.chips}>
        <Heartbeat at={probe.at} ok={probe.ok} />
        <Chip icon="timer-outline" text={`Cada ${Math.round(probe.intervalMs / 1000)} s`} />
        <Chip icon="notifications-outline" text={`Alarma ≤ ${Math.round(probe.worstCaseMs / 1000)} s`} />
      </View>
    </View>
  );
}

/** "Hace 1 s", con un punto que late en cada chequeo. */
function Heartbeat({ at, ok }: { at: number; ok: boolean }) {
  const [, tick] = useState(0);
  const v = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    const t = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(t);
  }, []);

  useEffect(() => {
    if (!at) return;
    v.setValue(1);
    Animated.timing(v, { toValue: 0, duration: 700, easing: Easing.out(Easing.quad), useNativeDriver: true }).start();
  }, [at, v]);

  const ago = at ? Math.max(0, Math.round((Date.now() - at) / 1000)) : null;
  const color = ok ? colors.safe : colors.danger;

  return (
    <View style={styles.chip}>
      <Animated.View
        style={[
          styles.beatDot,
          { backgroundColor: color, transform: [{ scale: v.interpolate({ inputRange: [0, 1], outputRange: [1, 1.9] }) }] },
        ]}
      />
      <Text style={styles.chipText}>{ago == null ? '—' : ago === 0 ? 'ahora' : `hace ${ago} s`}</Text>
    </View>
  );
}

// ---- Alarma -----------------------------------------------------------------

function AlarmCard({ canSnooze }: { canSnooze: boolean }) {
  const glow = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    const loop = Animated.loop(
      Animated.sequence([
        Animated.timing(glow, { toValue: 1, duration: 550, useNativeDriver: true }),
        Animated.timing(glow, { toValue: 0, duration: 550, useNativeDriver: true }),
      ]),
    );
    loop.start();
    return () => loop.stop();
  }, [glow]);

  return (
    <FadeIn>
      <View style={styles.alarmCard}>
        <Animated.View style={[StyleSheet.absoluteFill, styles.alarmGlow, { opacity: glow }]} />
        <Row>
          <Ionicons name="warning" size={26} color="#fff" />
          <View style={{ flex: 1 }}>
            <Text style={[styles.title, { color: '#fff' }]}>Alarma activa</Text>
            <Text style={[styles.small, { color: 'rgba(255,255,255,0.85)' }]}>Revisa la antena y el router.</Text>
          </View>
        </Row>
        <Pressable onPress={() => Vigia.acknowledge()} style={({ pressed }) => [styles.ackButton, pressed && { transform: [{ scale: 0.98 }] }]}>
          <Text style={styles.ackText}>LO VI</Text>
        </Pressable>
        {canSnooze && (
          <View style={styles.snoozeRow}>
            {[
              ['15 min', 15],
              ['1 h', 60],
              ['8 h', 480],
            ].map(([label, min]) => (
              <Pressable key={label} onPress={() => Vigia.snooze(min as number)} style={styles.snoozeButton}>
                <Text style={styles.snoozeText}>Posponer {label}</Text>
              </Pressable>
            ))}
          </View>
        )}
      </View>
    </FadeIn>
  );
}

// ---- Permisos ---------------------------------------------------------------

function Permissions({ permissions }: { permissions: VigiaState['permissions'] }) {
  const [tipsOpen, setTipsOpen] = useState(false);
  const items = [
    {
      ok: permissions.notifications,
      icon: 'notifications' as IconName,
      title: 'Notificaciones',
      detail: 'Para mostrar la alarma.',
      fix: () => Vigia.requestNotificationPermission(),
    },
    {
      ok: permissions.fullScreen,
      icon: 'expand' as IconName,
      title: 'Pantalla completa',
      detail: 'Para aparecer sobre la pantalla de bloqueo.',
      fix: () => Vigia.openFullScreenSettings(),
    },
    {
      ok: permissions.battery,
      icon: 'battery-charging' as IconName,
      title: 'Batería sin restricción',
      detail: 'Para que Android no detenga la vigilancia.',
      fix: () => Vigia.requestIgnoreBatteryOptimizations(),
    },
  ];
  const missing = items.filter((i) => !i.ok);

  return (
    <Card>
      {missing.length === 0 ? (
        <Row>
          <IconBadge icon="checkmark-done" color={colors.safe} />
          <View style={{ flex: 1 }}>
            <Text style={styles.title}>Lista para sonar</Text>
            <Text style={styles.small}>Todos los permisos están activos.</Text>
          </View>
        </Row>
      ) : (
        <>
          <Text style={styles.label}>Falta configurar</Text>
          {missing.map((i) => (
            <Row key={i.title}>
              <IconBadge icon={i.icon} color={colors.warn} />
              <View style={{ flex: 1 }}>
                <Text style={styles.body}>{i.title}</Text>
                <Text style={styles.small}>{i.detail}</Text>
              </View>
              <Pressable onPress={i.fix} style={styles.fixPill} hitSlop={6}>
                <Text style={styles.fixText}>Activar</Text>
              </Pressable>
            </Row>
          ))}
        </>
      )}

      <Pressable
        onPress={() => {
          LayoutAnimation.configureNext(LayoutAnimation.Presets.easeInEaseOut);
          setTipsOpen((o) => !o);
        }}
        style={styles.tipsHeader}>
        <Text style={[styles.small, { color: colors.text, flex: 1 }]}>Consejos para que no falle</Text>
        <Ionicons name={tipsOpen ? 'chevron-up' : 'chevron-down'} size={16} color={colors.muted} />
      </Pressable>
      {tipsOpen && (
        <View style={{ gap: space.xs }}>
          <Tip text={'En Ajustes → Wi-Fi → tu red, activa "Mantener conexión aunque no haya internet" si aparece.'} />
          <Tip text="En Xiaomi, Samsung, Huawei u Oppo, permite el inicio automático de Vigía." />
          <Tip text="Usa un teléfono viejo enchufado en modo Estación como sirena fija de la casa." />
        </View>
      )}
    </Card>
  );
}

function Tip({ text }: { text: string }) {
  return (
    <Row align="flex-start">
      <Text style={[styles.small, { color: colors.faint }]}>•</Text>
      <Text style={[styles.small, { flex: 1 }]}>{text}</Text>
    </Row>
  );
}

// ---- Historial --------------------------------------------------------------

function History({ history }: { history: VigiaState['history'] }) {
  return (
    <Card>
      <Text style={styles.label}>Últimas caídas</Text>
      {history.length === 0 ? (
        <Row>
          <Ionicons name="sparkles-outline" size={18} color={colors.faint} />
          <Text style={styles.small}>Sin caídas registradas.</Text>
        </Row>
      ) : (
        history.slice(0, 8).map((h, i, arr) => (
          <View key={h.startedAt} style={styles.timelineItem}>
            <View style={styles.timelineRail}>
              <View style={[styles.timelineDot, { backgroundColor: h.kind === 'network.lost' ? colors.warn : colors.danger }]} />
              {i < arr.length - 1 && <View style={styles.timelineLine} />}
            </View>
            <View style={{ flex: 1, paddingBottom: space.md }}>
              <Text style={styles.body}>
                {kindLabel(h.kind)} · {duration(h.endedAt - h.startedAt)}
              </Text>
              <Text style={styles.small}>
                {dateTime(h.startedAt)}
                {h.acknowledged ? ' · vista' : ''}
              </Text>
            </View>
          </View>
        ))
      )}
    </Card>
  );
}

// ---- Piezas -----------------------------------------------------------------

const sensitivityColor: Record<Sensitivity, string> = { FAST: colors.danger, NORMAL: colors.warn, TOLERANT: colors.safe };
const sensitivityHint: Record<Sensitivity, string> = {
  FAST: 'Ideal contra robos; puede sonar por microcortes del proveedor.',
  NORMAL: 'Equilibrio entre rapidez y falsas alarmas.',
  TOLERANT: 'Para proveedores con cortes frecuentes.',
};

function Card({ children }: { children: ReactNode }) {
  return <View style={styles.card}>{children}</View>;
}

function Row({ children, align = 'center' }: { children: ReactNode; align?: 'center' | 'flex-start' }) {
  return <View style={[styles.row, { alignItems: align }]}>{children}</View>;
}

function IconBadge({ icon, color }: { icon: IconName; color: string }) {
  return (
    <View style={[styles.badge, { backgroundColor: alpha(color === colors.faint ? '#5B6475' : color, 0.14) }]}>
      <Ionicons name={icon} size={20} color={color} />
    </View>
  );
}

function Chip({ icon, text }: { icon: IconName; text: string }) {
  return (
    <View style={styles.chip}>
      <Ionicons name={icon} size={13} color={colors.muted} />
      <Text style={styles.chipText}>{text}</Text>
    </View>
  );
}

function ArmedPill({ armed }: { armed: boolean }) {
  const c = armed ? colors.safe : colors.faint;
  return (
    <View style={[styles.pill, { borderColor: alpha(armed ? colors.safe : '#5B6475', 0.4) }]}>
      <View style={[styles.pillDot, { backgroundColor: c }]} />
      <Text style={[styles.pillText, { color: c }]}>{armed ? 'ARMADO' : 'DESARMADO'}</Text>
    </View>
  );
}

function Banner(p: { icon: IconName; color: string; text: string; action: string; onAction: () => void }) {
  return (
    <View style={[styles.banner, { borderColor: alpha(p.color, 0.35), backgroundColor: alpha(p.color, 0.08) }]}>
      <Ionicons name={p.icon} size={18} color={p.color} />
      <Text style={[styles.body, { flex: 1 }]}>{p.text}</Text>
      <Pressable onPress={p.onAction} hitSlop={8}>
        <Text style={{ color: p.color, fontWeight: '700' }}>{p.action}</Text>
      </Pressable>
    </View>
  );
}

function GhostButton({ icon, label, hint, onPress }: { icon: IconName; label: string; hint?: string; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} style={({ pressed }) => [styles.ghost, pressed && { backgroundColor: colors.surfaceHi }]}>
      <Ionicons name={icon} size={18} color={colors.text} />
      <Text style={styles.body}>{label}</Text>
      {hint && <Text style={[styles.small, { color: colors.faint }]}>· {hint}</Text>}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  content: { padding: space.md, gap: space.md, paddingBottom: 48 },

  header: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingTop: space.xs },
  brand: { color: colors.text, fontSize: 22, fontWeight: '800', letterSpacing: -0.3 },
  pill: { flexDirection: 'row', alignItems: 'center', gap: 6, borderWidth: 1, borderRadius: radius.pill, paddingHorizontal: 10, paddingVertical: 5 },
  pillDot: { width: 7, height: 7, borderRadius: 4 },
  pillText: { fontSize: 11, fontWeight: '800', letterSpacing: 1.2 },

  hero: { alignItems: 'center', paddingTop: space.sm, paddingBottom: space.sm },
  heroTitle: { ...type.hero, marginTop: space.xs },
  heroSubtitle: { color: colors.muted, fontSize: 15, marginTop: 2 },
  chips: { flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'center', gap: space.xs, marginTop: space.md },
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: radius.pill,
    paddingHorizontal: 11,
    paddingVertical: 6,
  },
  chipText: { color: colors.muted, fontSize: 12, fontWeight: '600' },
  beatDot: { width: 7, height: 7, borderRadius: 4 },

  card: {
    backgroundColor: colors.surface,
    borderRadius: radius.lg,
    borderWidth: 1,
    borderColor: colors.border,
    padding: space.md + 2,
    gap: space.md - 2,
  },
  row: { flexDirection: 'row', gap: space.sm + 2 },
  badge: { width: 40, height: 40, borderRadius: radius.sm, alignItems: 'center', justifyContent: 'center' },

  title: { color: colors.text, ...type.title },
  body: { color: colors.text, ...type.body },
  small: { color: colors.muted, ...type.small },
  label: { color: colors.faint, ...type.label },

  ghost: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: space.sm,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: radius.md,
    paddingVertical: 13,
    paddingHorizontal: space.md,
  },

  banner: { flexDirection: 'row', alignItems: 'center', gap: space.sm, borderWidth: 1, borderRadius: radius.md, padding: space.md },

  alarmCard: { backgroundColor: '#C62832', borderRadius: radius.lg, padding: space.md + 2, gap: space.md, overflow: 'hidden' },
  alarmGlow: { backgroundColor: colors.danger },
  ackButton: { backgroundColor: '#fff', borderRadius: radius.md, paddingVertical: 18, alignItems: 'center' },
  ackText: { color: '#C62832', fontSize: 20, fontWeight: '900', letterSpacing: 2 },
  snoozeRow: { flexDirection: 'row', gap: space.xs },
  snoozeButton: {
    flex: 1,
    borderWidth: 1,
    borderColor: 'rgba(255,255,255,0.45)',
    borderRadius: radius.sm,
    paddingVertical: 10,
    alignItems: 'center',
  },
  snoozeText: { color: '#fff', fontSize: 12, fontWeight: '700' },

  fixPill: { backgroundColor: alpha(colors.warn, 0.15), borderRadius: radius.pill, paddingHorizontal: 12, paddingVertical: 6 },
  fixText: { color: colors.warn, fontWeight: '800', fontSize: 12 },
  tipsHeader: { flexDirection: 'row', alignItems: 'center', paddingTop: space.xs, borderTopWidth: 1, borderTopColor: colors.border },

  timelineItem: { flexDirection: 'row', gap: space.sm + 2 },
  timelineRail: { alignItems: 'center', width: 12, paddingTop: 5 },
  timelineDot: { width: 10, height: 10, borderRadius: 5 },
  timelineLine: { flex: 1, width: 2, backgroundColor: colors.border, marginTop: 4 },
});
