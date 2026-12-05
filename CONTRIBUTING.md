# Contributing

1. Fork the repo and create a branch (`git checkout -b fix-something`).
2. Make your change and confirm `gradle assembleRelease` succeeds.
3. Test on a real device. Nearby transfers can't be tested on an emulator.
4. Open a pull request describing what changed and why.

Please keep UI changes smooth on low-end phones (avoid heavy recomposition and
large allocations in scrolling lists). By contributing you agree your work is
released under the MIT license.

Found a bug? Open an issue with your phone model, Android version, and steps to
reproduce.
