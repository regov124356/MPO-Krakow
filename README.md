# Wywóz śmieci (MPO Kraków)

Apka na tablet z Androidem (8.0+), która pokazuje harmonogram odbioru odpadów dla jednego adresu w Krakowie. Działa jako stały ekran: duży zegar, najbliższy odbiór, lista kolejnych terminów, ekran nie gaśnie.

## Skąd dane

Te same co w wyszukiwarce https://harmonogram.mpo.krakow.pl:

1. `POST https://kiedywywoz.pl/API/harmo_img/` z `token` zwraca listę ulic (JSON `[{id, name}]`)
2. ten sam adres z `ulica=<id>` zwraca numery budynków
3. `GET .../pdf/?id_numeru=<id>&token=...` zwraca PDF z harmonogramem

PDF jest zamieniany na tekst (pdfbox-android) i parsowany (`ScheduleParser.kt`). Harmonogram jest zapisywany lokalnie i odświeżany co 12 h, więc apka działa też bez internetu.

## Budowanie

**Android Studio:** File > Open > ten folder, poczekaj na synchronizację Gradle, potem Build > Build App Bundle(s) / APK(s) > Build APK(s). Plik: `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub:** workflow `.github/workflows/build.yml` buduje APK przy każdym pushu i publikuje go jako release `apk`. Na tablecie wystarczy otworzyć:

https://github.com/regov124356/MPO-Krakow/releases/download/apk/wywoz.apk

Przy pierwszym buildzie workflow sam dodaje Gradle wrapper do repo. Dodatkowo pobiera prawdziwy harmonogram dla testowego adresu, a wynik (tekst PDF i odczytane terminy) trafia do opisu release'u. Gdy build się wywali, log ląduje w release `build-log`.

Własny adres w teście na żywo: zmienne `TEST_STREET` i `TEST_NUMBER` (np. `Romanowicza` i `1 DM`).

## Aktualizacje

Numer wersji jest w `version.txt`. Apka sprawdza ten plik na GitHubie przy każdym otwarciu i po „Odśwież”, a w tle raz dziennie. Gdy jest wyższy niż jej wersja, pokazuje okno „Nowa wersja”, przycisk „Zaktualizuj” i powiadomienie. „Aktualizuj” pobiera APK w apce (z paskiem postępu) i od razu otwiera instalator Androida. Za pierwszym razem Android poprosi o zgodę na instalowanie aplikacji z tego źródła. Po zmianach w apce zwiększ liczbę w `version.txt`.

APK jest podpisywany stałym kluczem z `app/signing.b64`, więc kolejne wersje instalują się na poprzednią bez odinstalowywania.

## Instalacja na tablecie

Skopiuj APK na tablet, otwórz go i zezwól na instalację z nieznanych źródeł. Przy pierwszym uruchomieniu wybierz ulicę i numer.

## iPhone, PC i inne (web app)

Folder `docs/` to ta sama apka jako strona internetowa, publikowana przez GitHub Pages: https://regov124356.github.io/MPO-Krakow/

Na iPhonie otwórz ją w Safari, potem Udostępnij > Do ekranu początkowego. Działa na pełnym ekranie, z ikoną, także offline (z zapisanym harmonogramem). Aktualizuje się sama. PDF jest odczytywany przez pdf.js ładowany z jsDelivr.

Ta sama strona działa na komputerze (Chrome, Edge, Firefox, Safari) i na Androidzie w przeglądarce. Układ dopasowuje się do ekranu: telefon, tablet, monitor, pion i poziom.

## Obsługa

- **Odśwież**: pobiera harmonogram od nowa
- **Zmień adres**: wybór innej ulicy i numeru
- **Przypomnienie**: powiadomienie dzień przed odbiorem o wybranej godzinie (domyślnie 19:00), można wyłączyć
- przytrzymanie paska stanu na dole: pokazuje tekst odczytany z PDF (przydatne, gdy daty się nie wczytują)
