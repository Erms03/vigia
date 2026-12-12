import { StatusBar } from 'expo-status-bar';
import { ReactNode } from 'react';
import { Pressable, ScrollView, StyleSheet, Switch, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import Vigia from './modules/vigia-core';
import { dateTime, duration, kindLabel, netLabel, time } from './src/format';
import { useVigia } from './src/useVigia';

const C = {
  bg: '#121212',
  card: '#1E1E22',
  text: '#ECECEC',
  muted: '#A0A0A8',
  accent: '#B39DDB',
  ok: '#43A047',
  danger: '#E53935',
  gray: '#9E9E9E',
};

export default function App() {
  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      <SafeAreaView style={styles.root}>
        <MainScreen />
      </SafeAreaView>
    </SafeAreaProvider>
  );
}

function MainScreen() {
  const { net, settings, alarm, history, permissions } = useVigia();
  const snoozed = alarm.snoozedUntil > Date.now();
  const personal = settings.mode === 'PERSONAL';

  const statusColor = net === 'ONLINE' ? C.ok : net === 'CHECKING' ? C.gray : C.danger;
  const statusText = !settings.armed
    ? settings.rearmOnReconnect
      ? 'Desarmado: se arma solo al volver a casa'
      : 'Desarmado: no sonará'
    : snoozed
      ? `Pospuesto hasta las ${time(alarm.snoozedUntil)}`
      : 'Armado: sonará si se cae la conexión';

  return (
    <ScrollView contentContainerStyle={styles.content}>
      <Text style={styles.h1}>Vigía</Text>

      <Card>
        <View style={styles.row}>
          <View style={[styles.dot, { backgroundColor: statusColor }]} />
          <View style={{ flex: 1 }}>
            <Text style={styles.status}>{netLabel[net]}</Text>
            <Text style={styles.body}>{statusText}</Text>
          </View>
        </View>
      </Card>

      {alarm.ringing && (
        <Btn label="LO VI: DETENER ALARMA" kind="danger" onPress={() => Vigia.acknowledge()} />
      )}
      {snoozed && <Btn label="Quitar posponer" kind="outline" onPress={() => Vigia.cancelSnooze()} />}

      <Card>
        <SwitchRow label="Vigilancia armada" value={settings.armed} onChange={(v) => Vigia.setArmed(v)} />
        {personal && settings.armed && (
          <Btn label="Salgo de casa (se rearma al volver)" kind="outline" onPress={() => Vigia.leaveHome()} />
        )}
      </Card>

      <Card>
        <Text style={styles.h2}>Modo de este teléfono</Text>
        <View style={[styles.row, { gap: 8 }]}>
          <Chip label="Personal" selected={personal} onPress={() => Vigia.setMode('PERSONAL')} />
          <Chip label="Estación" selected={!personal} onPress={() => Vigia.setMode('STATION')} />
        </View>
        <Text style={styles.small}>
          {personal
            ? 'Suena cuando hay Wi-Fi pero no hay internet. Así no suena cuando sales de casa.'
            : 'Suena ante cualquier caída, también si desaparece el Wi-Fi (router apagado). Úsalo en un teléfono que se quede siempre en casa y enchufado.'}
        </Text>
        {personal && (
          <SwitchRow
            label="Sonar también si se pierde el Wi-Fi"
            value={settings.alarmOnNetworkLoss}
            onChange={(v) => Vigia.setAlarmOnNetworkLoss(v)}
          />
        )}
      </Card>

      <Btn label="Probar alarma (15 s)" kind="outline" onPress={() => Vigia.testAlarm()} />

      <Card>
        <Text style={styles.h2}>Permisos y ajustes</Text>
        <PermissionRow
          title="Notificaciones"
          detail="Necesario para mostrar la alarma."
          granted={permissions.notifications}
          onFix={() => Vigia.requestNotificationPermission()}
        />
        <PermissionRow
          title="Alarma a pantalla completa"
          detail="Para que aparezca sobre la pantalla de bloqueo."
          granted={permissions.fullScreen}
          onFix={() => Vigia.openFullScreenSettings()}
        />
        <PermissionRow
          title="Sin restricción de batería"
          detail="Evita que Android detenga la vigilancia."
          granted={permissions.battery}
          onFix={() => Vigia.requestIgnoreBatteryOptimizations()}
        />
        <Text style={styles.small}>
          También en Ajustes → Wi-Fi → tu red: activa "Mantener conexión aunque no haya internet" si tu teléfono
          lo ofrece. En Xiaomi, Samsung, Huawei u Oppo, permite el inicio automático y quita las restricciones de
          batería de Vigía.
        </Text>
      </Card>

      <Card>
        <Text style={styles.h2}>Últimas caídas</Text>
        {history.length === 0 && <Text style={styles.small}>Sin caídas registradas.</Text>}
        {history.slice(0, 10).map((h) => (
          <Text key={h.startedAt} style={styles.small}>
            {dateTime(h.startedAt)} · {kindLabel(h.kind)} · {duration(h.endedAt - h.startedAt)}
            {h.acknowledged ? ' · vista' : ''}
          </Text>
        ))}
      </Card>
    </ScrollView>
  );
}

function Card({ children }: { children: ReactNode }) {
  return <View style={styles.card}>{children}</View>;
}

function Btn({ label, kind, onPress }: { label: string; kind: 'danger' | 'outline'; onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [
        styles.btn,
        kind === 'danger' ? styles.btnDanger : styles.btnOutline,
        pressed && { opacity: 0.7 },
      ]}>
      <Text style={[styles.btnText, kind === 'danger' && { color: 'white', fontWeight: '800' }]}>{label}</Text>
    </Pressable>
  );
}

function Chip({ label, selected, onPress }: { label: string; selected: boolean; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} style={[styles.chip, selected && styles.chipSelected]}>
      <Text style={[styles.body, selected && { color: 'white', fontWeight: '700' }]}>{label}</Text>
    </Pressable>
  );
}

function SwitchRow({ label, value, onChange }: { label: string; value: boolean; onChange: (v: boolean) => void }) {
  return (
    <View style={styles.row}>
      <Text style={[styles.body, { flex: 1, fontSize: 16 }]}>{label}</Text>
      <Switch value={value} onValueChange={onChange} trackColor={{ true: C.accent }} />
    </View>
  );
}

function PermissionRow(p: { title: string; detail: string; granted: boolean; onFix: () => void }) {
  return (
    <View style={styles.row}>
      <Text style={{ fontSize: 20 }}>{p.granted ? '✅' : '⚠️'}</Text>
      <View style={{ flex: 1 }}>
        <Text style={styles.body}>{p.title}</Text>
        <Text style={styles.small}>{p.detail}</Text>
      </View>
      {!p.granted && (
        <Pressable onPress={p.onFix} hitSlop={8}>
          <Text style={{ color: C.accent, fontWeight: '700' }}>Activar</Text>
        </Pressable>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: C.bg },
  content: { padding: 16, gap: 12, paddingBottom: 32 },
  h1: { color: C.text, fontSize: 32, fontWeight: '900' },
  h2: { color: C.text, fontSize: 16, fontWeight: '700' },
  status: { color: C.text, fontSize: 22, fontWeight: '700' },
  body: { color: C.text, fontSize: 15 },
  small: { color: C.muted, fontSize: 13, lineHeight: 18 },
  card: { backgroundColor: C.card, borderRadius: 16, padding: 16, gap: 10 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  dot: { width: 28, height: 28, borderRadius: 14 },
  btn: { borderRadius: 28, paddingVertical: 14, paddingHorizontal: 16, alignItems: 'center' },
  btnDanger: { backgroundColor: C.danger, paddingVertical: 20 },
  btnOutline: { borderWidth: 1, borderColor: '#5A5A62' },
  btnText: { color: C.accent, fontSize: 15, fontWeight: '600' },
  chip: { borderWidth: 1, borderColor: '#5A5A62', borderRadius: 10, paddingVertical: 8, paddingHorizontal: 14 },
  chipSelected: { backgroundColor: '#4A4458', borderColor: '#4A4458' },
});
