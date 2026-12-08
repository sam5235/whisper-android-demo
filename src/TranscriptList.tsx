import { useCallback, useEffect, useState } from 'react';
import { FlatList, Pressable, Text, View } from 'react-native';
import WhisperTranscriber, { Segment } from '../modules/whisper-transcriber';
import { colors } from './theme';
import { PAGE } from './transcript';

function clock(us: number) {
  const s = Math.floor(us / 1e6);
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  return `${h}:${String(m).padStart(2, '0')}:${String(sec).padStart(2, '0')}`;
}

/** Reads the transcript from disk 50 lines at a time; the whole book is never in JS memory. */
export function TranscriptList({ refreshKey }: { refreshKey: number }) {
  const [items, setItems] = useState<Segment[]>([]);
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
      renderItem={({ item }) => (
        <View style={{ flexDirection: 'row', paddingVertical: 4 }}>
          <Text style={{ color: colors.muted, width: 64, fontVariant: ['tabular-nums'], fontSize: 12 }}>{clock(item.s)}</Text>
          <Text style={{ color: colors.body, flex: 1 }}>{item.t}</Text>
        </View>
      )}
    />
  );
}
