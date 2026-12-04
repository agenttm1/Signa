# TM Media Watermark

Android aplikacija (Kotlin + Jetpack Compose, minSdk 26) za grupno dodavanje watermarka na fotke za brand **TM Media** (@tm_m3d1a).

## Što radi
- Odabir više fotki odjednom (Photo Picker) ili preko izbornika **Podijeli** iz galerije.
- Watermark je na svakoj fotki na istom mjestu i u istoj veličini. Postavke su: kut ili sredina, veličina i margina kao % širine fotke, te prozirnost.
- **Pametan kontrast:** mjeri se svjetlina samo područja ispod watermarka, pa se bira bijeli ili crni. Prag je podesiv, a dostupan je i tanki obrub suprotne boje te ručni izbor bijelog ili crnog.
- **Kvaliteta:** rezolucija ostaje ista kao original. JPEG kvaliteta je 90–100 (zadano 95), a PNG je bez gubitka. EXIF i orijentacija se čuvaju, a GPS se po želji uklanja.
- Originali ostaju netaknuti. Nove fotke spremaju se u **Pictures/TM Media**.
- Fotke se obrađuju jedna po jedna u pozadini (WorkManager), uz obavijest s napretkom.
- Pregled uživo, ručna iznimka po fotki (povuci watermark ili ga ugasi), presetovi, gumb Podijeli nakon obrade i uvoz vlastitog PNG-a.

## Vlastiti logo
Ugrađeni watermarkovi su privremeni (tekst „TM MEDIA @tm_m3d1a”). Zamijeni ih svojima, s istim imenima:
```
app/src/main/assets/watermark_white.png
app/src/main/assets/watermark_black.png
```
Oba moraju biti transparentni PNG-ovi, po mogućnosti široki barem 1500 px. Nakon zamjene ponovno buildaj aplikaciju.
Logo možeš uvesti i bez buildanja, u aplikaciji: Postavke → „Uvezi vlastiti PNG”. Bijelu i crnu verziju aplikacija tada radi sama.

## Gotov APK
`apk/TM-Watermark-1.0.apk` je potpisan debug ključem i spreman za instalaciju.

## Build
Potrebno: JDK 17+ i Android SDK (najlakše preko Android Studija).

```bash
# Android Studio: File → Open → odaberi ovu mapu, pričekaj Gradle sync,
# zatim Build → Build App Bundle(s) / APK(s) → Build APK(s).

# ili iz terminala:
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit testovi
```
Ako SDK nije pronađen, napravi `local.properties` s retkom `sdk.dir=/putanja/do/Android/Sdk`.

## Instalacija na mobitel
**Način A: kabel i ADB**
1. Na mobitelu: Postavke → O telefonu → 7× dodirni „Broj verzije” (uključuje opcije za razvojne programere).
2. Postavke → Opcije za razvojne programere → uključi **USB otklanjanje pogrešaka**.
3. Spoji mobitel na računalo i potvrdi dozvolu na ekranu.
4. `adb install -r apk/TM-Watermark-1.0.apk`, ili u Android Studiju klikni ▶ Run.

**Način B: bez računala**
1. Prebaci APK na mobitel (Google Drive, e-mail, kabel...).
2. Otvori ga u aplikaciji Datoteke.
3. Android će tražiti dozvolu „Instaliraj nepoznate aplikacije” za tu aplikaciju. Dopusti i instaliraj.
4. Ako Play Protect upozori, odaberi „Ipak instaliraj” (aplikacija nije s Play trgovine).

> Napomena: release je potpisan debug ključem radi jednostavnosti. Za objavu na Play trgovini treba vlastiti keystore (Build → Generate Signed Bundle).
