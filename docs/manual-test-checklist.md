# Manual device checklist

Run on an Android 14+ device after installing the debug APK.

- [ ] Add, edit, search, connect, and delete a saved host.
- [ ] Connect to a disposable OpenSSH server with password authentication.
- [ ] Tap both the checkbox and its label to save a host password, reconnect using it, uncheck it, and confirm the app asks again.
- [ ] Delete a host with a saved password and confirm its encrypted credential is removed.
- [ ] Verify the first connection shows a SHA256 host-key fingerprint; test Trust Once, Trust Always, and Reject.
- [ ] Change the test server host key and verify the app refuses to connect without silently replacing the saved key.
- [ ] Generate an Ed25519 key, attach it to a host, and connect with public-key authentication.
- [ ] Import an unencrypted PEM key and connect; test an encrypted key/passphrase.
- [ ] From the Keys screen, select **Install** for a key and choose a server already pinned with Trust always; leave **Use this key for future connections** checked.
- [ ] Confirm installation requires password authentication, reports success, and adds one matching line to the server's `~/.ssh/authorized_keys` with restrictive directory/file permissions.
- [ ] Reopen the host and verify it uses SSH key authentication without asking for the server password. For imported encrypted keys, enter the key passphrase if required.
- [ ] Install the same key again and verify the server does not receive a duplicate line.
- [ ] Use `ls`, `vim`, `htop`, Ctrl/Alt toggles, Ctrl-C/D/Z/L/A/E/R/U/W, Home/End, PgUp/PgDn, Delete, Backspace, arrows, Esc, Tab, symbols, selection, copy, and paste.
- [ ] Toggle sticky Ctrl/Alt, press a character/navigation key, and verify the modifier applies once then clears.
- [ ] Test screen rotation, Gboard input, and an attached physical keyboard.
- [ ] Turn the screen off briefly and verify the foreground-session notification remains visible.
- [ ] Enable screenshot protection and verify Recents/screenshots redact the terminal.
- [ ] Export hosts, inspect the JSON to confirm no password/private key data, then import it.
- [ ] Confirm Android's automatic app backup is disabled.
