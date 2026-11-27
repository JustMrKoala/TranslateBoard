# TranslateBoard

Een fork van het **GrapheneOS stock-toetsenbord** (AOSP LatinIME, branch `17` van
[GrapheneOS/platform_packages_inputmethods_LatinIME](https://github.com/GrapheneOS/platform_packages_inputmethods_LatinIME))
met twee extra functies:

* **Emoji zoeken** – offline, in o.a. Nederlands en Engels (Unicode CLDR-trefwoorden via
  [emojibase](https://emojibase.dev)). Via het vergrootglas in het emoji-palet.
* **Inline vertalen** – typ tekst in de vertaalbalk en zie live de vertaling; tik op de
  vertaling of druk op Enter om hem in te voegen. Of vertaal met één tik de selectie / alle
  tekst in het tekstveld (met *Ongedaan maken*).

![Screenshots](docs/screenshots.png)

De rest is het ongewijzigde GrapheneOS-toetsenbord (zelfde lay-outs, woordenboeken, autocorrectie).

## Installeren

1. Download de APK (`TranslateBoard-release.apk`) en installeer hem.
2. Open **TranslateBoard** vanuit de app-lijst en volg de setup, of ga naar
   *Instellingen → Systeem → Toetsenbord → Schermtoetsenbord* en zet TranslateBoard aan.
3. Kies TranslateBoard als toetsenbord (toetsenbordknop in de navigatiebalk).

Het app-ID is `app.translateboard.keyboard`, dus hij staat los van het systeemtoetsenbord van
GrapheneOS; dat blijft gewoon bestaan.

## Gebruik

| Functie | Hoe |
| --- | --- |
| Emoji zoeken | Open het emoji-palet en tik op het **vergrootglas** (linksboven), typ bijv. `hart`, `kat`, `pizza`. Tik op een emoji om in te voegen; Enter voegt de beste treffer in. ✕ sluit. |
| Vertalen tijdens typen | Tik op het **vertaalicoon** rechts in de suggestiebalk (links naast de microfoon als die aan staat), typ je tekst. De vertaling verschijnt in de balk eronder; tik erop of druk Enter om in te voegen. |
| Ontvangen tekst vertalen | Selecteer tekst → **Vertalen** in het menu, of **Delen → Vertalen**. In WhatsApp: bericht lang indrukken → **Kopiëren**, open de vertaalbalk en tik op **Klembord vertalen**. Er verschijnt een venster met de vertaling naar *jouw taal* (instelbaar). |
| Veld/selectie vertalen | In de vertaalmodus met lege invoer: **Tekst in veld vertalen** (of **Selectie vertalen**). |
| Talen kiezen | Tik op de bron- (`Auto`) of doeltaal (`EN`) in de balk; ⇄ wisselt om. |

Backspace en Enter werken op het tekstveld zolang je zoek-/vertaalinvoer leeg is.

## Vertaaldiensten en privacy

Instelbaar onder *TranslateBoard-instellingen → Vertalen & emoji zoeken*:

* **Google Translate** (standaard, geen sleutel nodig)
* **Lingva** – privacyvriendelijke Google-frontend, eigen server instelbaar
* **LibreTranslate** – open source, zelf te hosten (server + optionele API-sleutel)
* **DeepL** – eigen (gratis) API-sleutel

Tekst wordt **alleen** verstuurd als je de vertaalfunctie gebruikt. In wachtwoordvelden is de
vertaalknop verborgen. Zolang je niet zoekt of vertaalt is het toetsenbord precies even hoog
als het gewone GrapheneOS-toetsenbord. Emoji zoeken werkt volledig offline. Wil je helemaal geen netwerk: trek op
GrapheneOS de *Netwerk*-toestemming van de app in (emoji zoeken blijft werken).

## TranslateBoard Lens (tekst op je scherm vertalen)

Aparte app (`lens/`) die tekst op je scherm leest met OCR, bijvoorbeeld berichten in WhatsApp
of tekst in een afbeelding, en die via het vertaalvenster van TranslateBoard vertaalt.

1. Installeer `TranslateBoard-Lens-*.apk` naast het toetsenbord.
2. Voeg de snelle-instellingentegel **Scherm vertalen** toe (knop in de app, of via het potlood
   in de snelle instellingen).
3. Tik op de tegel in de app met de tekst en kies *Volledig scherm*. Lens maakt één
   schermafbeelding, herkent de tekst en markeert de stukken tekst.
4. Tik op het bericht (of meerdere) en daarna op **Vertalen**. Zonder selectie vertaalt
   **Alles vertalen** de hele pagina.

**Zwevende knop:** tik in de Lens-app op *Zwevende knop starten*. Geef de toestemming
*Weergeven boven andere apps* en één keer toestemming voor schermopname. Daarna staat er een
ronde knop bovenop al je apps (versleepbaar); één tik vertaalt het scherm, zonder opnieuw
toestemming te vragen. Zolang de knop aan staat, toont Android het schermdelen-icoon in de
statusbalk. Stoppen kan in de app of via de melding. Als de knop aan staat, gebruikt ook de
tegel deze sessie.

Je kunt ook een screenshot of foto delen met **Tekst in afbeelding vertalen**, of in de app op
*Afbeelding openen* tikken.

Privacy: Lens heeft **geen internettoestemming**. De tekstherkenning (Tesseract, open source)
gebeurt op je telefoon en de schermafbeelding wordt niet opgeslagen. Alleen de tekst die jij
kiest gaat naar de vertaaldienst van het toetsenbord. In de app kies je welke talen herkend
worden (o.a. Nederlands, Engels, Duits, Frans, Spaans, Italiaans, Portugees, Pools, Turks,
Russisch, Oekraïens, Grieks, Arabisch, Chinees, Japans, Koreaans); meer talen is trager.

## Bouwen

Vereist JDK 17+, Android SDK (platform 36, build-tools 36.1.0, NDK 28.2.13676358, CMake 3.22.1)
en Gradle 8.14.

```sh
echo "sdk.dir=/pad/naar/android-sdk" > local.properties
gradle assembleRelease            # -> build/outputs/apk/release/TranslateBoard-release.apk
```

De APK wordt ondertekend met `keystore/translateboard.jks` (wachtwoord `translateboard`), zodat
updates over elkaar heen geïnstalleerd kunnen worden. Gebruik voor je eigen builds liever een
eigen sleutel via de omgevingsvariabelen `TB_KEYSTORE`, `TB_KEYSTORE_PASSWORD`, `TB_KEY_ALIAS`
en `TB_KEY_PASSWORD` (let op: een APK met een andere sleutel kan niet over een bestaande
installatie heen worden geüpdatet).

GitHub Actions (`.github/workflows/build.yml`) bouwt bij elke push een APK als artifact.

De Lens-app: `gradle :lens:assembleRelease`. De Tesseract-taalmodellen (~45 MB) worden bij de
eerste build gedownload van `raw.githubusercontent.com/tesseract-ocr/tessdata_fast`; de
OCR-bibliotheek komt van JitPack.

### Tests

```sh
tools/build-host-jni.sh build/hostlib     # native lib voor de host (voor integratietests)
gradle testReleaseUnitTest -Dtb.hostlib=$PWD/build/hostlib
# optioneel: -Dtb.network.tests=true (echte Google-vertaling), -Dtb.screenshots=<map>
```

### Emoji-trefwoorden bijwerken

```sh
npm pack emojibase-data && tar xzf emojibase-data-*.tgz
python3 tools/emoji/gen_emoji_keywords.py package java/assets/emoji
```

## Wat is er veranderd t.o.v. GrapheneOS

* `build.gradle`, `settings.gradle`, `native/jni/CMakeLists.txt`: Gradle/CMake-build (de
  originele `Android.bp` is ongewijzigd).
* Eigen app-ID, dictionary-provider-authority en `HIDE_SOFT_INPUT`-permissie, zodat de app naast
  het systeemtoetsenbord kan staan; launcher-icoon voor de setup.
* `java/src/com/android/inputmethod/latin/translateboard/`: werkbalk, emoji-zoekindex,
  vertaalclient en instellingen.
* `LatinIME.java`: toetsaanslagen gaan naar de werkbalk zolang zoeken/vertalen actief is.
* `EmojiPalettesView`: zoekknop in het emoji-palet.
* `INTERNET`-permissie (alleen gebruikt voor vertalen).

Licentie: Apache 2.0 (zoals AOSP LatinIME). Emoji-data: emojibase-data (MIT).
