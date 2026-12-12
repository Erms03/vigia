import { useEffect, useRef, useState } from 'react';
import { Animated, Pressable, StyleSheet, Text, View } from 'react-native';

import { colors, radius } from '../theme';

/** Control segmentado con un indicador que se desliza con resorte hasta la opción elegida. */
export function Segmented<T extends string>({
  options,
  value,
  onChange,
  accent = colors.text,
}: {
  options: { value: T; label: string }[];
  value: T;
  onChange: (v: T) => void;
  accent?: string;
}) {
  const [width, setWidth] = useState(0);
  const index = Math.max(0, options.findIndex((o) => o.value === value));
  const x = useRef(new Animated.Value(index)).current;

  useEffect(() => {
    Animated.spring(x, { toValue: index, useNativeDriver: true, speed: 18, bounciness: 6 }).start();
  }, [index, x]);

  const segment = width / options.length;

  return (
    <View style={styles.track} onLayout={(e) => setWidth(e.nativeEvent.layout.width - 8)}>
      {width > 0 && (
        <Animated.View
          style={[
            styles.thumb,
            { width: segment, transform: [{ translateX: Animated.multiply(x, segment) }] },
          ]}
        />
      )}
      {options.map((o) => {
        const selected = o.value === value;
        return (
          <Pressable key={o.value} style={styles.option} onPress={() => onChange(o.value)} hitSlop={4}>
            <Text style={[styles.label, selected && { color: accent }]}>{o.label}</Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  track: {
    flexDirection: 'row',
    backgroundColor: colors.bg,
    borderRadius: radius.sm + 4,
    padding: 4,
    borderWidth: 1,
    borderColor: colors.border,
  },
  thumb: {
    position: 'absolute',
    top: 4,
    bottom: 4,
    left: 4,
    borderRadius: radius.sm,
    backgroundColor: colors.surfaceHi,
    borderWidth: 1,
    borderColor: 'rgba(255,255,255,0.10)',
  },
  option: { flex: 1, paddingVertical: 11, alignItems: 'center' },
  label: { color: colors.muted, fontSize: 14, fontWeight: '700' },
});
