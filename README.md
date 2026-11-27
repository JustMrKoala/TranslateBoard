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

## Talen

* **Vertalen:** ruim 130 talen (wat Google Translate ondersteunt), waaronder **Fries**. In de
  taalkiezer staan je laatst gebruikte talen bovenaan. Andere vertaaldiensten (DeepL,
  LibreTranslate) ondersteunen minder talen en geven anders een foutmelding.
* **Typen in het Fries:** zet *Fries* aan onder *Instellingen → Talen* van TranslateBoard. QWERTY
  met dezelfde lange-druk-letters als Nederlands (â, ê, ô, û, ú, é …) en de euro; er is nog geen
  Fries woordenboek, dus geen woordsuggesties.
* **Emoji zoeken:** 12 talen (CLDR), o.a. Nederlands en Engels.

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

Vertalingen worden **per zin onthouden** (op je telefoon, in de privémap van de app). Dezelfde
tekst wordt dus niet opnieuw verstuurd, en als je tijdens het live vertalen iets aanpast, gaat
alleen de gewijzigde zin opnieuw naar de vertaaldienst; nieuwe zinnen gaan samen in één
verzoek. Uitzetten of wissen kan in de instellingen (*Vertalingen onthouden*, *Bewaarde
vertalingen wissen*).

Tekst wordt **alleen** verstuurd als je de vertaalfunctie gebruikt. In wachtwoordvelden is de
vertaalknop verborgen. Zolang je niet zoekt of vertaalt is het toetsenbord precies even hoog
als het gewone GrapheneOS-toetsenbord. Emoji zoeken werkt volledig offline. Wil je helemaal geen netwerk: trek op
GrapheneOS de *Netwerk*-toestemming van de app in (emoji zoeken blijft werken).

## Scherm vertalen (OCR)

Voor tekst die je niet kunt selecteren, zoals berichten in WhatsApp of tekst in een afbeelding:

1. Tik op het vertaalicoon in de suggestiebalk en dan op **Scherm vertalen**, of houd het
   vertaalicoon ingedrukt.
2. Het toetsenbord verdwijnt en Android vraagt om toestemming voor één schermopname; kies
   *Volledig scherm*.
3. De tekst op het scherm wordt herkend en meteen vertaald naar *jouw taal*: de vertaling
   staat over de originele tekst heen, in de kleur van het bericht. Tik op een tekst om het
   origineel te zien (nog eens tikken: vertaling); **Origineel** onderaan wisselt alles.
   Houd een tekst vast voor het vertaalvenster met details. **Kopiëren** kopieert wat je ziet.

**Meer vertalen dan op één scherm past:** tik in dat scherm onderaan op het
venster-icoon om de **zwevende vertaalknop** aan te zetten (eenmalig: toestemming *Weergeven
boven andere apps*). Die knop is even groot als het vertaalicoon in de suggestiebalk en blijft
bovenop je apps staan (versleepbaar). Scroll verder en tik erop: het scherm wordt meteen
opnieuw gelezen, zonder nieuwe toestemmingsvraag. Uitzetten met hetzelfde icoon of via de
melding; zolang de knop aan staat toont Android het schermdelen-icoon in de statusbalk.

Er is ook een snelle-instellingentegel **Scherm vertalen**, en je kunt een screenshot of foto
delen met **Tekst in afbeelding vertalen**.

De tekstherkenning (Tesseract, open source) gebeurt op je telefoon en de schermafbeelding
wordt niet bewaard; alleen de tekst die jij kiest gaat naar de vertaaldienst. Welke talen
herkend worden kies je in de instellingen (*Scherm vertalen: talen herkennen*). 16 talen zitten
in de app (o.a. Nederlands, Engels, Duits, Frans, Spaans, Turks, Russisch, Arabisch, Chinees,
Japans, Koreaans); ruim 60 andere, zoals **Fries**, worden gedownload (1–6 MB per taal, van
GitHub/tessdata_fast) zodra je ze aanzet. Meer talen tegelijk is trager.

De laatste versie zonder schermvertaling (kleiner, 23 MB) staat in [`release/`](release/).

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

De Tesseract-taalmodellen (~45 MB) voor schermvertaling worden bij de eerste build gedownload
van `raw.githubusercontent.com/tesseract-ocr/tessdata_fast`; de OCR-bibliotheek
(Tesseract4Android) komt van JitPack.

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
