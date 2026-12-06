# Gson deserializes the Store catalogue models reflectively via Unsafe and inspects
# generic field signatures (List<Release>, List<Collaborator>, etc.) at runtime.
# Keep field names, annotations, and generic signatures under R8 full mode.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepclassmembers class org.matrix.vector.ui.store.OnlineModule { <fields>; }
-keepclassmembers class org.matrix.vector.ui.store.Collaborator { <fields>; }
-keepclassmembers class org.matrix.vector.ui.store.AdditionalAuthor { <fields>; }
-keepclassmembers class org.matrix.vector.ui.store.Release { <fields>; }
-keepclassmembers class org.matrix.vector.ui.store.ReleaseAsset { <fields>; }

# Compose rememberSaveable serializes Kotlin enums (e.g. LogTab, StoreSort, ThemeMode) via
# ObjectInputStream.readEnum -> Enum.valueOf -> values(), which R8 otherwise strips.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
