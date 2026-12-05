# Contributing

1. Fork the repo and create a branch (`git checkout -b fix-something`).
2. Make your change and confirm `gradle assembleRelease` succeeds.
3. Test on a real device. Nearby transfers can't be tested on an emulator.
4. Open a pull request describing what changed and why.

## Style

- Keep UI changes smooth on low-end phones: avoid heavy recomposition and large
  allocations in scrolling lists.
- Code comments are short (3 to 5 words) and written in Bisaya, with a little
  humor. Keep that tradition going.
- Don't add screenshots or assets that contain other companies' logos or
  copyrighted artwork.

By contributing you agree your work is released under the MIT License.

Found a bug? Open an issue with your phone model, Android version, and steps to
reproduce.
