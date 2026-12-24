package com.ssaid.changer.core;

public final class AppEntry {
    public final String packageName;
    public final String label;
    public final int appId;
    public final int uid;
    public final int userId;
    public final String ssaid;
    public final boolean ssaidLoaded;
    public final boolean hasOverride;
    public final String iconPath;
    public final boolean iconFromArchive;
    public final String signingDigest;
    public final String sharedWithPackage;
    public final int signatureGroupSize;
    public final int state;
    public final String note;
    public final boolean labelResolved;
    public final String searchText;

    public AppEntry(String packageName, String label, int appId,
                    String ssaid, boolean ssaidLoaded,
                    boolean hasOverride, String iconPath,
                    String signingDigest, String sharedWithPackage,
                    int signatureGroupSize) {
        this(packageName, label, appId, AppCatalog.UNKNOWN_UID, 0, ssaid,
                ssaidLoaded, hasOverride, iconPath, false, signingDigest,
                sharedWithPackage, signatureGroupSize,
                ssaid != null ? AppCatalog.STATE_HAS_ENTRY
                        : AppCatalog.STATE_NO_ENTRY,
                null, true);
    }

    public AppEntry(String packageName, String label, int appId, int uid,
                    int userId, String ssaid, boolean ssaidLoaded,
                    boolean hasOverride, String iconPath,
                    boolean iconFromArchive,
                    String signingDigest, String sharedWithPackage,
                    int signatureGroupSize, int state, String note,
                    boolean labelResolved) {
        this.packageName = packageName;
        this.label = label;
        this.appId = appId;
        this.uid = uid;
        this.userId = userId;
        this.ssaid = ssaid;
        this.ssaidLoaded = ssaidLoaded;
        this.hasOverride = hasOverride;
        this.iconPath = iconPath;
        this.iconFromArchive = iconFromArchive;
        this.signingDigest = signingDigest;
        this.sharedWithPackage = sharedWithPackage;
        this.signatureGroupSize = signatureGroupSize;
        this.state = state;
        this.note = note;
        this.labelResolved = labelResolved;
        this.searchText = (label + "\n" + packageName + "\n"
                + (ssaid == null ? "" : ssaid))
                .toLowerCase(java.util.Locale.ROOT);
    }

    public boolean hasEntry() {
        return ssaid != null;
    }

    public boolean canSave() {
        return appId > 0 && uid > 0;
    }
}
