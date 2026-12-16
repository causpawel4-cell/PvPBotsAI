# PvPBotsAI 1.0.0

Pierwszy, testowy etap pluginu dla serwera Paper.

## Ważne ograniczenie tej wersji
Ta wersja tworzy NPC typu Zombie w zbroi netheritowej, z własną nazwą i prostym wyborem celów. **Nie tworzy jeszcze prawdziwych fake-playerów**: bot nie pojawia się na liście TAB jako gracz i nie obsługuje skinów. Komenda `skin` jest na razie informacyjna. Nie chcę udawać, że te funkcje działają, skoro wymagają osobnego systemu pakietów.

## Wymagania
- Paper 1.21.11
- Java 21
- Maven 3.9+

## Budowanie
W katalogu projektu uruchom:
```bash
mvn clean package
```
Gotowy plik znajdziesz w:
`target/PvPBotsAI-1.0.0.jar`

## Instalacja na Falix
1. Zbuduj JAR lokalnie.
2. Zatrzymaj serwer.
3. Wgraj JAR do folderu `plugins`.
4. Uruchom serwer.
5. Sprawdź `/plugins` i `/pvpbot`.

## Komendy
- `/pvpbot create <nick>` — tworzy bota obok Ciebie.
- `/pvpbot remove <nick>` — usuwa bota.
- `/pvpbot removeall` — usuwa wszystkie boty.
- `/pvpbot list` — pokazuje boty.
- `/pvpbot target <nick-bota> <gracz>` — wskazuje gracza jako cel.

Wszystkie komendy wymagają `pvpbot.admin` (domyślnie OP).

## Uwaga
AI korzysta z nawigacji i walki mobów Minecrafta. To nie jest jeszcze symulacja ludzkiego PvP (W-tap, crystal PvP, shield disable, inventory management). To baza do dalszego rozwoju.
