import { StatusBar } from 'expo-status-bar';
import { JobScreen } from './src/JobScreen';

export default function App() {
  return (
    <>
      <JobScreen />
      <StatusBar style="dark" />
    </>
  );
}
