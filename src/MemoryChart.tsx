import { Text, View } from 'react-native';
import Svg, { Line, Polyline } from 'react-native-svg';
import { colors } from './theme';

/** Sparkline of app memory (PSS, MB). Flat is the goal. */
export function MemoryChart({ series, width = 320, height = 96 }: { series: number[]; width?: number; height?: number }) {
  if (series.length < 2) {
    return <Text style={{ color: colors.muted, fontSize: 12 }}>Memory graph appears after the first samples (every 30 s).</Text>;
  }
  const min = Math.min(...series);
  const max = Math.max(...series);
  const span = Math.max(max - min, 50); // at least a 50 MB range so noise doesn't look like growth
  const pts = series
    .map((v, i) => `${(i / (series.length - 1)) * width},${height - ((v - min) / span) * (height - 8) - 4}`)
    .join(' ');
  return (
    <View>
      <Svg width={width} height={height}>
        <Line x1={0} y1={height - 1} x2={width} y2={height - 1} stroke={colors.line} strokeWidth={1} />
        <Polyline points={pts} fill="none" stroke={colors.accent} strokeWidth={2} />
      </Svg>
      <Text style={{ color: colors.muted, fontSize: 12 }}>
        {series[series.length - 1].toFixed(0)} MB now · min {min.toFixed(0)} · max {max.toFixed(0)} MB
      </Text>
    </View>
  );
}
