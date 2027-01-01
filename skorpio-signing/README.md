# SkorpioNet signing key

The private signing key for the SkorpioNet builds of Termux, its plugins and the AI Control app is **not in this repo**.
This repo is public. The key is kept in two Actions secrets, `SKORPIO_KEY_B64` (the PKCS#12 file in base64) and
`SKORPIO_KEY_PASS` (its passphrase), and on Paul's own devices.

Every Termux app and plugin on the phone must be signed with this same key.

The key used before 2027-01-01 was stored here encrypted (`keystore.jks.enc`, still in the history). It is retired: no
installed app was ever signed with it, and nothing signed with it should be trusted.
