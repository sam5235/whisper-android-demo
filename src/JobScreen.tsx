import { useEffect, useRef, useState } from 'react';
import { Alert, PermissionsAndroid, Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { ModelId } from '../modules/whisper-transcriber';
import { MemoryChart } from './MemoryChart';
import { ensureModel, pickBook } from './models';
import { resumeInfo } from './resume';
import { needsTranscriptRefresh } from './transcript';
import { colors } from './theme';
import { TranscriptList } from './TranscriptList';
import { useJob } from './useJob';

function hours(us: number) { return (us / 3.6e9).toFixed(2); }

export function JobScreen() {
  const job = useJob();
  const [model, setModel] = useState<ModelId>('base');
  const [book, setBook] = useState<{ uri: string; name: string } | null>(null);
  const [download, setDownload] = useState<string | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);
  const busy = job.state === 'loading' || job.state === 'running';

  useEffect(() => {
    if (Platform.OS === 'android' && Platform.Version >= 33) {
      PermissionsAndroid.request('android.permission.POST_NOTIFICATIONS');
    }
  }, []);
  useEffect(() => { if (!busy) setRefreshKey((k) => k + 1); }, [busy]);
  // Show the first lines as they arrive, not only after the job stops.
  const count = job.status?.segmentCount ?? 0;
  const shownCount = useRef(0);
  useEffect(() => {
    if (needsTranscriptRefresh(shownCount.current, count)) setRefreshKey((k) => k + 1);
    shownCount.current = count;
  }, [count]);
  // Show the saved job's model, so Resume really resumes it.
  const savedModel = job.status?.modelId;
  useEffect(() => { if (savedModel) setModel(savedModel); }, [savedModel]);

  const fileUri = book?.uri ?? job.status?.fileUri ?? null;

  const action = resumeInfo(job.status, model, book?.uri ?? null);

  function onStart() {
    if (!fileUri) return;
    if (!action.discardsTranscript) { run(false); return; }
    Alert.alert('Replace the saved transcript?', 'Starting this deletes the transcript of the current job.', [
      { text: 'Cancel', style: 'cancel' },
      { text: 'Replace', style: 'destructive', onPress: () => run(true) },
    ]);
  }

  async function run(discard: boolean) {
    if (!fileUri) return;
    setDownload('Checking model…');
    try {
      await ensureModel(model, (f, name) => setDownload(f >= 1 ? null : `Downloading ${name}: ${(f * 100).toFixed(0)}%`));
    } catch (e) {
      setDownload(`Download failed: ${String(e)}`);
      return;
    }
    try {
      await job.start(fileUri, model, discard);
    } catch (e) {
      setDownload(`Couldn't start: ${String(e)}`);
    }
  }

  const s = job.status;
  return (
    <View style={styles.page}>
      <Text style={styles.eyebrow}>ON-DEVICE WHISPER</Text>
      <Text style={styles.title}>Audiobook transcription<Text style={{ color: colors.accent }}>.</Text></Text>

      <View style={styles.row}>
        {(['base', 'tiny'] as ModelId[]).map((m) => (
          <Pressable key={m} disabled={busy} onPress={() => setModel(m)} style={[styles.chip, model === m && styles.chipOn]}>
            <Text style={{ color: model === m ? '#fff' : colors.brand }}>Whisper {m}</Text>
          </Pressable>
        ))}
      </View>

      <Pressable disabled={busy} style={styles.secondary} onPress={async () => { const b = await pickBook(); if (b) setBook(b); }}>
        <Text style={{ color: colors.brand }}>{book ? book.name : fileUri ? 'Current book (tap to change)' : 'Pick audiobook'}</Text>
      </Pressable>

      <View style={styles.row}>
        {busy ? (
          <Pressable style={styles.primary} onPress={job.stop}><Text style={styles.primaryText}>Stop</Text></Pressable>
        ) : (
          <Pressable disabled={!fileUri} style={[styles.primary, !fileUri && { opacity: 0.5 }]} onPress={onStart}>
            <Text style={styles.primaryText}>{action.label}</Text>
          </Pressable>
        )}
      </View>

      {download && <Text style={styles.small}>{download}</Text>}
      <Text style={styles.status}>
        {job.state}
        {s && s.durationUs > 0 ? ` · ${job.progressPct.toFixed(1)}% · ${hours(s.offsetUs)} of ${hours(s.durationUs)} h` : ''}
        {s ? ` · ${s.segmentCount} segments` : ''}
        {job.realTimeFactor != null ? ` · RTF ${job.realTimeFactor.toFixed(2)}` : ''}
      </Text>
      {job.message && <Text style={[styles.small, { color: colors.danger }]}>{job.message}</Text>}

      <Text style={styles.h2}>Memory</Text>
      <MemoryChart series={job.pssSeries} />

      <Text style={styles.h2}>Transcript</Text>
      <View style={{ flex: 1 }}><TranscriptList refreshKey={refreshKey} bookUri={job.status?.fileUri ?? null} /></View>
    </View>
  );
}

const styles = StyleSheet.create({
  page: { flex: 1, backgroundColor: colors.paper, padding: 20, paddingTop: 56 },
  eyebrow: { color: colors.accentText, fontSize: 11, fontWeight: '600', letterSpacing: 0.9 },
  title: { color: colors.ink, fontSize: 26, fontWeight: '600', marginBottom: 16 },
  row: { flexDirection: 'row', gap: 8, marginBottom: 12 },
  chip: { borderRadius: 999, borderWidth: 1, borderColor: colors.brand, paddingHorizontal: 14, paddingVertical: 6 },
  chipOn: { backgroundColor: colors.brand },
  secondary: { borderRadius: 10, backgroundColor: colors.paperAlt, padding: 12, marginBottom: 12 },
  primary: { borderRadius: 999, backgroundColor: colors.brand, paddingHorizontal: 24, paddingVertical: 12 },
  primaryText: { color: '#fff', fontWeight: '600' },
  status: { color: colors.ink, marginVertical: 8 },
  small: { color: colors.muted, fontSize: 12 },
  h2: { color: colors.ink, fontSize: 16, fontWeight: '600', marginTop: 16, marginBottom: 8 },
});
