import { useCallback, useEffect, useRef, useState } from 'react';
import { useAudioPlayer, useAudioPlayerStatus } from 'expo-audio';
import { FlatList, Pressable, Text, View } from 'react-native';
import WhisperTranscriber, { Segment } from '../modules/whisper-transcriber';
import { colors } from './theme';
import { PAGE } from './transcript';
import { tapAction } from './playback';

function clock(us: number) {
  const s = Math.floor(us / 1e6);
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  return `${h}:${String(m).padStart(2, '0')}:${String(sec).padStart(2, '0')}`;
}

/**
 * Reads the transcript from disk 50 lines at a time; the whole book is never in JS memory.
 * Tapping a line plays the book from that line's start time (the player loads on first tap).
 */
export function TranscriptList({ refreshKey, bookUri }: { refreshKey: number; bookUri: string | null }) {
  const [items, setItems] = useState<Segment[]>([]);
  const player = useAudioPlayer(null);
  const status = useAudioPlayerStatus(player);
  const [lineUs, setLineUs] = useState<number | null>(null);
  const loadedUri = useRef<string | null>(null);

  function onTap(startUs: number) {
    if (!bookUri) return;
    const a = tapAction(lineUs == null ? null : { startUs: lineUs, playing: status.playing }, startUs);
    if (a.kind === 'pause') { player.pause(); return; }
    if (a.kind === 'resume') { player.play(); return; }
    if (loadedUri.current !== bookUri) { player.replace(bookUri); loadedUri.current = bookUri; }
    setLineUs(startUs);
    player.seekTo(a.seconds).then(() => player.play());
  }

  const [page, setPage] = useState(0);
  const [end, setEnd] = useState(false);

  const load = useCallback(async (p: number) => {
    const next = await WhisperTranscriber.readPage(p, PAGE);
    setItems((prev) => (p === 0 ? next : prev.concat(next)));
    setEnd(next.length < PAGE);
    setPage(p + 1);
  }, []);

  useEffect(() => { load(0); }, [load, refreshKey]);

  return (
    <FlatList
      data={items}
      keyExtractor={(it, i) => `${it.s}-${i}`}
      onEndReached={() => { if (!end) load(page); }}
      onEndReachedThreshold={0.5}
      ListEmptyComponent={<Text style={{ color: colors.muted }}>No transcript yet.</Text>}
      ListFooterComponent={end && items.length > 0 ? (
        <Pressable onPress={() => load(0)}><Text style={{ color: colors.brand, padding: 8 }}>Reload</Text></Pressable>
      ) : undefined}
      renderItem={({ item }) => {
        const active = item.s === lineUs;
        return (
          <Pressable onPress={() => onTap(item.s)} accessibilityRole="button"
            accessibilityLabel={`Play from ${clock(item.s)}`}
            style={{ flexDirection: 'row', paddingVertical: 4, backgroundColor: active ? colors.highlight : undefined, borderLeftWidth: 3, borderLeftColor: active ? colors.accent : 'transparent', paddingLeft: 6 }}>
            <Text style={{ color: active ? colors.accentText : colors.muted, width: 64, fontVariant: ['tabular-nums'], fontSize: 12 }}>
              {active ? (status.playing ? '▶ ' : '❚❚ ') : ''}{clock(item.s)}
            </Text>
            <Text style={{ color: colors.body, flex: 1 }}>{item.t}</Text>
          </Pressable>
        );
      }}
    />
  );
}
