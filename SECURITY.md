# Security

SSAID Changer is a root tool. It edits `/data/system/users/<userId>/settings_ssaid.xml`
after taking a timestamped backup, writes through a temporary file, and
re-reads the result to verify. The app has no internet permission; its
only permission is `QUERY_ALL_PACKAGES`, needed to list installed apps.

The Instant Apply overrides file is readable by other apps
(`xposedsharedprefs` plus legacy permissions) so the system-server hook
can read it. It contains only the replacement Android IDs you chose.

Report security issues through GitHub issues. Include your Android
version, root manager, and LSPosed framework if relevant, and use the
in-app log export (Settings, Data) after checking it for anything you do
not want to share.
