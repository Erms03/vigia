import Ionicons from '@expo/vector-icons/Ionicons';
import { ComponentProps, useEffect, useRef } from 'react';
import { Animated, Easing, StyleSheet, View } from 'react-native';

import { alpha, colors } from '../theme';

type IconName = ComponentProps<typeof Ionicons>['name'];

const SIZE = 168;
const RINGS = 3;

/**
 * Orbe de estado: un núcleo con ondas que se expanden en bucle, como un radar.
 * Late más rápido cuando hay alarma. `beat` cambia en cada chequeo y da un pulso al núcleo.
 */
export function StatusOrb({ color, icon, urgent, beat }: { color: string; icon: IconName; urgent: boolean; beat: number }) {
  const waves = useRef([...Array(RINGS)].map(() => new Animated.Value(0))).current;
  const pulse = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    const period = urgent ? 1100 : 3200;
    const loops = waves.map((w, i) =>
      Animated.loop(
        Animated.sequence([
          Animated.delay((period / RINGS) * i),
          Animated.timing(w, { toValue: 1, duration: period, easing: Easing.out(Easing.quad), useNativeDriver: true }),
          Animated.timing(w, { toValue: 0, duration: 0, useNativeDriver: true }),
        ]),
      ),
    );
    loops.forEach((l) => l.start());
    return () => loops.forEach((l) => l.stop());
  }, [urgent, waves]);

  useEffect(() => {
    if (!beat) return;
    pulse.setValue(0);
    Animated.timing(pulse, { toValue: 1, duration: 650, easing: Easing.out(Easing.cubic), useNativeDriver: true }).start();
  }, [beat, pulse]);

  const coreScale = pulse.interpolate({ inputRange: [0, 0.25, 1], outputRange: [1, 1.06, 1] });

  return (
    <View style={styles.wrap}>
      {waves.map((w, i) => (
        <Animated.View
          key={i}
          style={[
            styles.ring,
            {
              borderColor: color,
              opacity: w.interpolate({ inputRange: [0, 0.2, 1], outputRange: [0, 0.45, 0] }),
              transform: [{ scale: w.interpolate({ inputRange: [0, 1], outputRange: [0.62, 1.35] }) }],
            },
          ]}
        />
      ))}
      <View style={[styles.halo, { backgroundColor: alpha(color, 0.08) }]} />
      <Animated.View
        style={[
          styles.core,
          {
            backgroundColor: alpha(color, 0.14),
            borderColor: alpha(color, 0.55),
            shadowColor: color,
            transform: [{ scale: coreScale }],
          },
        ]}>
        <Ionicons name={icon} size={46} color={color} />
      </Animated.View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { width: SIZE * 1.35, height: SIZE * 1.35, alignItems: 'center', justifyContent: 'center' },
  ring: { position: 'absolute', width: SIZE, height: SIZE, borderRadius: SIZE / 2, borderWidth: 1.5 },
  halo: { position: 'absolute', width: SIZE * 0.86, height: SIZE * 0.86, borderRadius: SIZE },
  core: {
    width: SIZE * 0.6,
    height: SIZE * 0.6,
    borderRadius: SIZE,
    borderWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
    elevation: 18,
    shadowOpacity: 0.6,
    shadowRadius: 24,
    backgroundColor: colors.surface,
  },
});
