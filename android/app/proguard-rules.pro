# Firestore maps documents by hand (no reflection), nothing extra to keep.
-dontwarn org.slf4j.**
# WorkManager's Room database is created reflectively; R8 full mode strips its no-arg constructor.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
