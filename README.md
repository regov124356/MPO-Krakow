# Wywóz śmieci (MPO Kraków)

Apka na tablet z Androidem (8.0+), która pokazuje harmonogram odbioru odpadów dla jednego adresu w Krakowie. Działa jako stały ekran: duży zegar, najbliższy odbiór, lista kolejnych terminów, ekran nie gaśnie.

## Skąd dane

Te same co w wyszukiwarce https://harmonogram.mpo.krakow.pl:

1. `POST https://kiedywywoz.pl/API/harmo_img/` z `token` zwraca listę ulic (JSON `[{id, name}]`)
2. ten sam adres z `ulica=<id>` zwraca numery budynków
3. `GET .../pdf/?id_numeru=<id>&token=...` zwraca PDF z harmonogramem

PDF jest zamieniany na tekst (pdfbox-android) i parsowany (`ScheduleParser.kt`). Harmonogram jest zapisywany lokalnie i odświeżany co 12 h, więc apka działa też bez internetu.

## Budowanie

**Android Studio:** File > Open > ten folder, poczekaj na synchronizację Gradle, potem Build > Build App Bundle(s) / APK(s) > Build APK(s).

**GitHub:** workflow `.github/workflows/build.yml` przy każdym pushu buduje APK i uruchamia testy. Osobny krok pobiera prawdziwy harmonogram dla testowego adresu (zmienne `TEST_STREET` i `TEST_NUMBER`, np. `Romanowicza` i `1 DM`), wynik jest w logu akcji.

Najnowsze APK: [Releases](https://github.com/regov124356/MPO-Krakow/releases/latest)

## Wydanie nowej wersji

1. Zmień numer w `version.txt` (postać `1.2.3`).
2. Dopisz sekcję `## 1.2.3` z listą zmian na górze `CHANGELOG.md`.
3. Wypchnij na `main`.

Gdy wydania `v1.2.3` jeszcze nie ma, workflow buduje podpisane APK i publikuje wydanie „Wywóz śmieci 1.2.3” z plikiem `WywozSmieci-1.2.3.apk` i listą zmian z `CHANGELOG.md`.

Podpis APK: sekrety `KEYSTORE_B64` (plik PKCS12 w base64, alias `release`) i `KEYSTORE_PASSWORD` w Settings, Secrets and variables, Actions. Kolejne wersje instalują się na poprzednią bez odinstalowywania.

## Aktualizacje

Apka sprawdza najnowsze wydanie przez API GitHuba przy każdym otwarciu i po „Odśwież”, a w tle raz dziennie. Gdy jest nowsze, pokazuje okno „Nowa wersja” z listą zmian, przyciski „Aktualizuj” i „Później” oraz powiadomienie. „Aktualizuj” pobiera APK w apce (z paskiem postępu) i od razu otwiera instalator Androida. Za pierwszym razem Android poprosi o zgodę na instalowanie aplikacji z tego źródła.

## Instalacja na tablecie

Skopiuj APK na tablet, otwórz go i zezwól na instalację z nieznanych źródeł. Przy pierwszym uruchomieniu wybierz ulicę i numer.

## iPhone, PC i inne (web app)

Folder `docs/` to ta sama apka jako strona internetowa, publikowana przez GitHub Pages: https://regov124356.github.io/MPO-Krakow/

Na iPhonie otwórz ją w Safari, potem Udostępnij > Do ekranu początkowego (strona sama to podpowiada, dopóki nie zaznaczysz „Nie pokazuj więcej”). Działa na pełnym ekranie, z ikoną, także offline (z zapisanym harmonogramem). Aktualizuje się sama. PDF jest odczytywany przez pdf.js ładowany z jsDelivr.

Ta sama strona działa na komputerze (Chrome, Edge, Firefox, Safari) i na Androidzie w przeglądarce. Układ dopasowuje się do ekranu: telefon, tablet, monitor, pion i poziom.

## Obsługa

- **Odśwież**: pobiera harmonogram od nowa
- **Zmień adres**: wybór innej ulicy i numeru
- **Przypomnienie**: powiadomienie dzień przed odbiorem o wybranej godzinie (domyślnie 19:00), można wyłączyć
- przytrzymanie paska stanu na dole: pokazuje tekst odczytany z PDF (przydatne, gdy daty się nie wczytują)
