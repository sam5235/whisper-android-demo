import { Directory, File, Paths } from 'expo-file-system';
import * as DocumentPicker from 'expo-document-picker';
import WhisperTranscriber, { ModelId } from '../modules/whisper-transcriber';

const FILES = ['onnx/encoder_model_quantized.onnx', 'onnx/decoder_model_merged_quantized.onnx', 'tokenizer.json'];

/** Downloads the public Whisper ONNX files once into the folder the native side reads from. */
export async function ensureModel(modelId: ModelId, onProgress: (fraction: number, file: string) => void): Promise<void> {
  const dir = new Directory('file://' + (await WhisperTranscriber.modelDir(modelId)));
  for (let i = 0; i < FILES.length; i++) {
    const name = FILES[i].split('/').pop()!;
    const dest = new File(dir, name);
    if (dest.exists && (dest.size ?? 0) > 0) continue;
    const part = new File(dir, name + '.part');
    if (part.exists) part.delete();
    const url = `https://huggingface.co/onnx-community/whisper-${modelId}/resolve/main/${FILES[i]}`;
    await File.downloadFileAsync(url, part, {
      idempotent: true,
      onProgress: ({ bytesWritten, totalBytes }) =>
        onProgress((i + (totalBytes > 0 ? bytesWritten / totalBytes : 0)) / FILES.length, name),
    });
    part.move(dest);
  }
  onProgress(1, 'done');
}

/** Lets the user pick an audiobook and copies it once into app storage (the cache can be cleared, and resume needs the file). */
export async function pickBook(): Promise<{ uri: string; name: string } | null> {
  const res = await DocumentPicker.getDocumentAsync({ type: 'audio/*', copyToCacheDirectory: true, multiple: false });
  if (res.canceled) return null;
  const asset = res.assets[0];
  const books = new Directory(Paths.document, 'books');
  if (!books.exists) books.create();
  const dest = new File(books, asset.name);
  if (dest.exists) dest.delete();
  await new File(asset.uri).move(dest);
  return { uri: dest.uri, name: asset.name };
}
