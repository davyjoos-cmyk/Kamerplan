# Kamerplan

Teken een kamer op schaal, zet er meubels in (ook van IKEA) en kijk of alles past. Met 3D, indelingshulp, huisplan, zonlicht, materiaalberekening, pdf op schaal en een schaalmodel voor de 3D-printer. Dezelfde pagina draait in de browser en als Android-app.

## App installeren

1. Open **Releases** en download `kamerplan.apk` op je gsm.
2. Open het bestand en sta installeren uit deze bron toe als Android dat vraagt.
3. Is er een nieuwe versie, dan meldt de app dat bovenaan. Tik op **Werk bij**. Je kamers blijven staan.

Zelf kijken of er een update is: menu, **Zoek update**. De app werkt zonder internet, alleen de updateknop gebruikt het.

## Kamers overzetten

De app en de webversie delen hun kamers niet. Maak in de ene een back-up (menu, **Back-up maken**) en zet die in de andere terug (**Back-up terugzetten**). In de app komen bestanden in `Download/Kamerplan`, ook de automatische back-up (`kamerplan-auto-ma.json` tot `-zo.json`, één per weekdag).

IKEA en de productnamen zijn merken van Inter IKEA Systems B.V. Deze app is niet van of met IKEA.

## Hoe het werkt

| Map | Wat |
| --- | --- |
| `web/index.html` | De hele pagina. Dit bestand pas je aan. |
| `web/app-shim.js` | Koppelt bewaren aan Android. |
| `android/` | De app die de pagina toont. |
| `tools/build_www.py` | Maakt de pagina klaar voor gebruik zonder internet. |
| `tools/smoke.*` | Test de app in een emulator. |

Bij elke push naar `main` bouwt GitHub Actions de apk, test ze in een emulator en maakt dan een release.
De repository moet openbaar zijn, anders kan de updateknop de releases niet zien.

## Sleutel

Elke versie wordt met dezelfde sleutel ondertekend, anders kan ze niet over de vorige geïnstalleerd worden.
De eerste build maakt die sleutel zelf en bewaart hem bij **Releases** in het concept "Sleutel".

- Publiceer of verwijder dat concept niet. Als concept is het alleen zichtbaar voor wie schrijfrechten heeft.
- Download beide bestanden een keer als reservekopie.
- Liever geheimen? Zet `KAMER_KS_B64` (het bestand als base64) en `KAMER_KS_PASS` bij Settings, Secrets and variables, Actions. Die gaan voor.

## Licenties van onderdelen

Lettertype Hanken Grotesk (SIL OFL, zie `web/fonts`) en three.js (MIT, zie `web/lib`).

## Antwoorden en prijzen

Een antwoord van Gemini overnemen: selecteer de tekst in de AI-app en deel ze met Kamerplan, of kopieer ze en tik in Kamerplan op **Gekopieerd antwoord plakken**. Je ziet altijd eerst wat er zou veranderen.

In de Android-app kan het ook zonder kopiëren: vul onder Menu > Voorkeuren en prijzen > Claude instellen een eigen API-sleutel van Anthropic in. De sleutel staat versleuteld op het toestel en komt niet in de back-up of in deze repo. Je betaalt per vraag aan Anthropic.

De prijzen die de app invult, pas je aan onder Menu > Voorkeuren en prijzen > Prijzen bijwerken.

## Google Drive en samen werken

Eén bestand in Google Drive is de gedeelde database voor al je toestellen: kamers, foto's, eigen meubels, aangepaste prijzen en voorkeuren. Er is geen aanmelding bij Google in de app nodig; je kiest het bestand in het venster van Android.

1. Op het toestel met je kamers: Menu > Google Drive > **Nieuwe database maken**, en bewaar `kamerplan.json` in Google Drive.
2. Op je tablet: installeer de app, Menu > Google Drive > **Bestaande database openen**, en kies datzelfde bestand.

Wijzigingen van twee kanten worden samengevoegd. Een API-sleutel gaat nooit mee en vul je op elk toestel zelf in.
