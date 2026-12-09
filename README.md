![Long audiobooks in 4 GB of RAM: Whisper on Android](docs/images/hero.png)

# Whisper on Android, for long audiobooks

An Android app that turns long audiobooks into text, right on the device. It uses OpenAI's Whisper model.

- **Steady memory.** It works on 30 seconds of audio at a time, so a longer book doesn't need more memory.
- **Picks up where it left off.** It saves as it goes, so closing the app doesn't lose your progress.
- **Private.** Your audio stays on the device. The app only goes online to download the model.

Built with React Native, Expo, Kotlin and ONNX Runtime.

## Demo

I force-stop the app in the middle of a book, open it again, and it carries on.

![The app is stopped at 4.95 hours into a book, opened again, and carries on from there](docs/images/resume.gif)

## Results so far

Tested with a 13.4-hour book on an Android emulator with 4 GB of RAM. **Not tested on a real phone yet.**

| | |
|---|---|
| Book done | 6.2 hours so far, still running |
| Memory growth | 4 MB over the first 4.1 hours of audio |
| Highest memory use | 781 MB (debug build) |
| Stopped and resumed | 3 times, with no lost or repeated text |

![Memory stays level over the first 4.1 hours of audio](docs/results/emulator-4gb-pride-part1.png)

See the [full results](docs/results/emulator-4gb-pride.md), including what went wrong and how I fixed it.

## Try it

You need Node, Android Studio, and an Android phone or emulator.

```bash
git clone https://github.com/sam5235/whisper-android-demo.git
cd whisper-android-demo
npm install
npx expo run:android
```

Then pick an audiobook and tap **Start**. The model downloads the first time.

## How it works

1. Read the next 30 seconds of audio.
2. Turn it into text with Whisper.
3. Save the text, then save the position in the book.
4. Repeat until the book ends.

If the app is closed, it starts again from the last saved position. [Technical details](docs/details.md) covers the design choices, tests and measuring tools.

## Next

- Finish the full book.
- Test on a real 4 GB phone.
- Check how accurate the text is.

## License

[MIT](LICENSE)
