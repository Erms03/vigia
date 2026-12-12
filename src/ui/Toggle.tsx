import { useEffect, useRef } from 'react';
import { Animated, Pressable, StyleSheet } from 'react-native';

import { colors } from '../theme';

const W = 52;
const H = 30;
const KNOB = 24;

/** Interruptor con animación de resorte y color que acompaña el estado. */
export function Toggle({ value, onChange, color = colors.safe }: { value: boolean; onChange: (v: boolean) => void; color?: string }) {
  const v = useRef(new Animated.Value(value ? 1 : 0)).current;

  useEffect(() => {
    Animated.spring(v, { toValue: value ? 1 : 0, useNativeDriver: false, speed: 20, bounciness: 8 }).start();
  }, [value, v]);

  return (
    <Pressable onPress={() => onChange(!value)} hitSlop={10} accessibilityRole="switch" accessibilityState={{ checked: value }}>
      <Animated.View
        style={[
          styles.track,
          { backgroundColor: v.interpolate({ inputRange: [0, 1], outputRange: [colors.surfaceHi, color] }) },
        ]}>
        <Animated.View
          style={[
            styles.knob,
            { transform: [{ translateX: v.interpolate({ inputRange: [0, 1], outputRange: [3, W - KNOB - 3] }) }] },
          ]}
        />
      </Animated.View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  track: { width: W, height: H, borderRadius: H, justifyContent: 'center', borderWidth: 1, borderColor: colors.border },
  knob: { width: KNOB, height: KNOB, borderRadius: KNOB, backgroundColor: '#fff', elevation: 3 },
});
