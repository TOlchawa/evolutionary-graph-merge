# evolutionary-graph-merge

Biblioteka Java 21 do **scalania kilku grafów z etykietami w jeden graf** w sytuacji, gdy nie wiadomo
na pewno, które wierzchołki i krawędzie z różnych grafów opisują ten sam obiekt. Zamiast twardych
identyfikatorów dostaje ona **częściowe, probabilistyczne dopasowanie**: dla wybranych par elementów
prawdopodobieństwo, że to „to samo”, a dla pozostałych informację „nie wiem”. Najlepszy spójny plan
scalenia wyszukuje **algorytm ewolucyjny**.

Typowy przykład: kilka robotów buduje własne mapy otoczenia (grafy obiektów i relacji między nimi),
a centrala chce złożyć z nich jedną wspólną mapę. Obiekty nie mają globalnych identyfikatorów, a
podobieństwo wynika tylko z etykiet, typów czy sąsiedztwa. Działającą aplikację demonstracyjną
znajdziesz w repozytorium [robot-graph-fusion-demo](https://github.com/TOlchawa/robot-graph-fusion-demo).

## Dlaczego algorytm ewolucyjny?

Decyzje o scaleniu nie są niezależne. Jeśli scalisz dwie krawędzie, musisz scalić też ich końce; jeśli
dwa wierzchołki na pewno się różnią, żadna grupa nie może zawierać ich obu, nawet pośrednio przez
trzeci graf. Przestrzeń możliwych planów rośnie kombinatorycznie, a zachłanne „scal wszystko powyżej
progu” łatwo utyka w złym wyborze. Algorytm ewolucyjny utrzymuje populację **zawsze spójnych** planów,
krzyżuje je i mutuje (scalenie pary, odłączenie elementu od grupy) i wybiera te o najwyższym fitness.

## Instalacja (JitPack)

Biblioteka jest publikowana przez [JitPack](https://jitpack.io/#TOlchawa/evolutionary-graph-merge).
Wersją jest tag albo hash commitu z tego repozytorium.

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>

<dependencies>
    <dependency>
        <groupId>com.github.TOlchawa</groupId>
        <artifactId>evolutionary-graph-merge</artifactId>
        <version>4e0eb70bb9571c6cc505e2e976a49a1b04c0b840</version>
    </dependency>
</dependencies>
```

Gradle:

```kotlin
repositories { maven("https://jitpack.io") }
dependencies { implementation("com.github.TOlchawa:evolutionary-graph-merge:4e0eb70bb9571c6cc505e2e976a49a1b04c0b840") }
```

Wymagana jest Java 21. Publiczne API jest w pakiecie `dev.graphmerge` (moduł JPMS `dev.graphmerge`);
pakiet `dev.graphmerge.internal` nie jest eksportowany.

## Podobieństwo: 0, 1 i „nieznane”

Funkcja podobieństwa (`SimilarityFunction`) dostaje dwa elementy z **różnych** grafów i zwraca
`Similarity`. To najważniejsza decyzja, jaką podejmujesz jako użytkownik biblioteki:

| Wartość | Znaczenie | Wpływ na wynik |
|---|---|---|
| `Similarity.known(1.0)` | na pewno ten sam obiekt | najsilniejszy dowód za scaleniem (+1 do fitness) |
| `Similarity.known(p)`, `0 < p < 1` | prawdopodobieństwo, że to ten sam obiekt | dowód `2p − 1`: powyżej 0.5 zachęca do scalenia, poniżej 0.5 zniechęca |
| `Similarity.known(0.0)` | na pewno **różne** obiekty | **twarde ograniczenie**: te elementy nigdy nie trafią do jednej grupy |
| `Similarity.unknown()` | brak informacji | zero dowodu w obie strony; samo „nie wiem” nigdy nie inicjuje scalenia |

Dlaczego `unknown` to nie to samo co `0.5`? Wartość 0.5 to świadoma ocena „50 na 50”, a `unknown`
mówi, że nie masz żadnych danych (np. robot nie widział etykiety obiektu). Dzięki temu dwa elementy
bez dowodów mogą zostać scalone tylko wtedy, gdy wymuszają to inne, znane dopasowania, na przykład
krawędzie, które je łączą.

Jeśli Twoja funkcja zwraca `Double`, użyj adaptera, w którym `null` albo `-1` oznacza „nieznane”:

```java
SimilarityFunction<VertexRef<String>> vertexSimilarity = SimilarityFunction.fromNullable(
        (first, second) -> {
            String l1 = labels.get(first.vertex());
            String l2 = labels.get(second.vertex());
            if (l1 == null || l2 == null) return null;   // albo -1.0: nie wiadomo
            return l1.equals(l2) ? 0.9 : 0.0;             // 0.0: na pewno różne
        });
```

Dla krawędzi, o których nic nie wiesz, wystarczy `SimilarityFunction.unknown()`.

Uwaga praktyczna: funkcja jest wywoływana dla każdej pary elementów z różnych grafów, a wyniki są
cache'owane na czas jednego uruchomienia (statystyki zwraca `EvolutionResult.similarityStatistics()`).
Funkcja nie powinna zwracać `null` z `similarity(...)`; do tego służy `Similarity.unknown()`.

## Minimalny przykład: `mergeGraphs`

Dwa roboty widzą drzwi i krzesło, drugi dodatkowo lampę. Wierzchołki są porównywane po etykietach.

```java
import dev.graphmerge.*;
import java.util.List;
import java.util.Map;

Map<String, String> labels = Map.of(
        "a1", "door", "a2", "chair",
        "b1", "door", "b2", "chair", "b3", "lamp");

Graph<String, String> robotA = Graph.undirected(
        List.of("a1", "a2"),
        List.of(new Edge<>("a-e1", "a1", "a2")));
Graph<String, String> robotB = Graph.undirected(
        List.of("b1", "b2", "b3"),
        List.of(new Edge<>("b-e1", "b1", "b2"), new Edge<>("b-e2", "b2", "b3")));

SimilarityFunction<VertexRef<String>> vertexSimilarity = (first, second) -> {
    String l1 = labels.get(first.vertex());
    String l2 = labels.get(second.vertex());
    if (l1 == null || l2 == null) return Similarity.unknown();
    return l1.equals(l2) ? Similarity.known(0.9) : Similarity.known(0.0);
};
SimilarityFunction<EdgeRef<String, String>> edgeSimilarity = SimilarityFunction.unknown();

EvolutionResult<String, String> result = EvolutionaryGraphMerger.mergeGraphs(
        List.of(robotA, robotB),
        vertexSimilarity,
        edgeSimilarity,
        EvolutionConfig.defaults());

MergePlan<String, String> plan = result.bestPlan();
plan.vertexGroups().forEach(group -> System.out.println(group.members()));
System.out.println("fitness = " + result.bestFitness().total());
```

Wynik:

```
[VertexRef[graphIndex=0, vertex=a1], VertexRef[graphIndex=1, vertex=b1]]
[VertexRef[graphIndex=0, vertex=a2], VertexRef[graphIndex=1, vertex=b2]]
[VertexRef[graphIndex=1, vertex=b3]]
fitness = 1.5
```

Skąd 1.5? Dwa scalenia wierzchołków dają dowód `2 × (2 · 0.9 − 1) = 1.6`, a każde scalenie kosztuje
domyślnie `0.05` (`vertexMergeCost`), czyli `1.6 − 0.1 = 1.5`. Koszt scalenia chroni przed
„sklejaniem wszystkiego” tam, gdzie dowody są słabe. Krawędzie zostały osobno, bo ich podobieństwo
jest nieznane, a samo „nie wiem” nie wystarcza do scalenia.

Kilka rzeczy, które warto wiedzieć o modelu:

- `VertexRef` i `EdgeRef` zawierają indeks grafu wejściowego, więc ta sama wartość w dwóch grafach
  to dwa różne elementy.
- Jedna grupa zawiera najwyżej jeden element z każdego grafu.
- Plan jest zawsze spójny: scalone krawędzie łączą scalone wierzchołki (`EdgeGroup.endpointA/B` to
  indeksy w `MergePlan.vertexGroups()`).
- Gotowy graf zbudujesz przez `plan.toGraph(vertexFactory, edgeIdFactory)`, gdzie sam decydujesz,
  jak reprezentować grupę, np. `group -> String.join("+", group.members().stream().map(VertexRef::vertex).toList())`.

Parametry algorytmu i fitness ustawisz przez `EvolutionConfig.builder()` (m.in. `populationSize`,
`maxGenerations`, `stagnationLimit`, `randomSeed`, `vertexWeight`, `edgeWeight`, `vertexMergeCost`,
`edgeMergeCost`, `initialThresholds`, `safeguards`, `minLinkEvidence`). `randomSeed` ustala ziarno generatora losowego, co ułatwia
odtwarzanie przebiegów.

## Zabezpieczenia: `MergeSafeguard`

Domyślnie para z podobieństwem „nieznane” niczego nie blokuje. To bywa pułapką: gdy dwie
krawędzie są do siebie bardzo podobne, scalenie krawędzi scala też ich końce. Wierzchołek bez
żadnego własnego dowodu może więc zostać scalony tylko dlatego, że „opłaciła” to krawędź.

Zabezpieczenia włączasz flagami (domyślnie żadna nie jest włączona, więc zachowanie się nie zmienia):

```java
EvolutionConfig config = EvolutionConfig.builder()
        .safeguards(MergeSafeguards.RECOMMENDED)   // albo .safeguards(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE)
        .minLinkEvidence(0.5)                      // domyślnie 0.5
        .build();
```

| Flaga | Co gwarantuje |
| --- | --- |
| `REQUIRE_VERTEX_EVIDENCE` | Każda scalona grupa wierzchołków jest spójna w grafie „mocnych dowodów”: par ze znanym p > `minLinkEvidence`. Wystarczy łańcuch A~B, B~C (para A–C może być nieznana), ale żaden wierzchołek nie dołączy bez własnego mocnego powiązania. |
| `REQUIRE_EDGE_EVIDENCE` | W scalonej grupie krawędzi żadna para nie ma podobieństwa „nieznane”. |
| `CHECK_SYMMETRY` | Przy pierwszym porównaniu pary funkcja jest wołana też z zamienionymi argumentami; inna odpowiedź to `IllegalStateException` z nazwą pary. Podwaja liczbę wywołań funkcji, więc najlepiej w testach. |
| `REPORT_UNSUPPORTED_GROUPS` | Niczego nie blokuje: `EvolutionResult.unsupportedVertexGroups()` mówi, ile scalonych grup wierzchołków nie ma spójnego dowodu. Pozwala zmierzyć, co zmieni `REQUIRE_VERTEX_EVIDENCE`, zanim ją włączysz. |

Gotowe zestawy: `MergeSafeguards.NONE` (domyślny), `RECOMMENDED` (`REQUIRE_VERTEX_EVIDENCE` i
`REPORT_UNSUPPORTED_GROUPS`) i `STRICT` (wszystkie flagi). Funkcja podobieństwa, która zwróci
`null`, zawsze daje wyjątek z nazwą pary; zwracaj `Similarity.unknown()`.
Reguły są niezmiennikiem planu, więc obowiązują przy każdej operacji: przy mutacjach, krzyżowaniu
i przy `improve(previousPlan)`. Scalenie z poprzedniego planu, które nie ma dowodu, zostaje rozbite.

Dlaczego domyślny próg to 0.5: wkład pary w fitness wynosi 2p − 1, więc jest dodatni dopiero
od p > 0.5. Mocny dowód to para, która sama opłaca swoje scalenie.

## Zabezpieczenia: `MergeSafeguard`

Domyślnie para z podobieństwem „nieznane” niczego nie blokuje. To bywa pułapką: gdy dwie
krawędzie są do siebie bardzo podobne, scalenie krawędzi scala też ich końce. Wierzchołek bez
żadnego własnego dowodu może więc zostać scalony tylko dlatego, że „opłaciła” to krawędź.

Zabezpieczenia włączasz flagami (domyślnie żadna nie jest włączona, więc zachowanie się nie zmienia):

```java
EvolutionConfig config = EvolutionConfig.builder()
        .safeguards(MergeSafeguards.RECOMMENDED)   // albo .safeguards(MergeSafeguard.REQUIRE_VERTEX_EVIDENCE)
        .minLinkEvidence(0.5)                      // domyślnie 0.5
        .build();
```

| Flaga | Co gwarantuje |
| --- | --- |
| `REQUIRE_VERTEX_EVIDENCE` | Każda scalona grupa wierzchołków jest spójna w grafie „mocnych dowodów”: par ze znanym p > `minLinkEvidence`. Wystarczy łańcuch A~B, B~C (para A–C może być nieznana), ale żaden wierzchołek nie dołączy bez własnego mocnego powiązania. |
| `REQUIRE_EDGE_EVIDENCE` | W scalonej grupie krawędzi żadna para nie ma podobieństwa „nieznane”. |
| `CHECK_SYMMETRY` | Przy pierwszym porównaniu pary funkcja jest wołana też z zamienionymi argumentami; inna odpowiedź to `IllegalStateException` z nazwą pary. Podwaja liczbę wywołań funkcji, więc najlepiej w testach. |
| `REPORT_UNSUPPORTED_GROUPS` | Niczego nie blokuje: `EvolutionResult.unsupportedVertexGroups()` mówi, ile scalonych grup wierzchołków nie ma spójnego dowodu. Pozwala zmierzyć, co zmieni `REQUIRE_VERTEX_EVIDENCE`, zanim ją włączysz. |

Gotowe zestawy: `MergeSafeguards.NONE` (domyślny), `RECOMMENDED` (`REQUIRE_VERTEX_EVIDENCE` i
`REPORT_UNSUPPORTED_GROUPS`) i `STRICT` (wszystkie flagi). Funkcja podobieństwa, która zwróci
`null`, zawsze daje wyjątek z nazwą pary; zwracaj `Similarity.unknown()`.
Reguły są niezmiennikiem planu, więc obowiązują przy każdej operacji: przy mutacjach, krzyżowaniu
i przy `improve(previousPlan)`. Scalenie z poprzedniego planu, które nie ma dowodu, zostaje rozbite.

Dlaczego domyślny próg to 0.5: wkład pary w fitness wynosi 2p − 1, więc jest dodatni dopiero
od p > 0.5. Mocny dowód to para, która sama opłaca swoje scalenie.

## Kiedy `improve(previousPlan)`

`mergeGraphs` zaczyna ewolucję od zera. Gdy grafy **zmieniły się tylko trochę** (robot dopisał
nowy obiekt, zniknęła krawędź), szkoda tracić poprzedni wynik. Wtedy:

```java
EvolutionaryGraphMerger<String, String> merger = new EvolutionaryGraphMerger<>(
        List.of(robotA, robotBUpdated), vertexSimilarity, edgeSimilarity, config);
EvolutionResult<String, String> next = merger.improve(previous.bestPlan());
```

Co robi `improve`:

1. przenosi stary plan na nowe dane: elementy, które przetrwały, zachowują grupy, nowe zaczynają jako
   pojedyncze grupy, a scalenia, które stały się niedozwolone (np. podobieństwo spadło do 0), są
   rozbijane, a nie przywracane;
2. ocenia ten plan przy **aktualnych** funkcjach podobieństwa i używa go jako punktu startu ewolucji;
3. zwraca wynik zastępujący plan bazowy tylko wtedy, gdy jest od niego **ściśle lepszy**.

**Ważne: pozycja grafu na liście to jego tożsamość.** Plan zapamiętuje elementy jako
`VertexRef(graphIndex, wartość)` i `EdgeRef(graphIndex, krawędź)`. Jeśli usuniesz graf ze środka listy
albo zmienisz kolejność, indeksy się przesuną i stare grupy zostaną zgubione albo, gdy lokalne
identyfikatory się powtarzają, przypisane do niewłaściwego źródła. Dlatego każde źródło (np. robot)
powinno zawsze zajmować tę samą pozycję; brakujące źródło zastąp pustym grafem. Jeśli kolejność
musi się zmienić, zacznij od nowa (`mergeGraphs` albo nowy `ContinuousGraphMerger`).

Dzięki temu wynik jest stabilny (grupy nie „skaczą” bez powodu) i szybciej dochodzi do dobrego
rozwiązania. Pamiętaj, że fitness obliczony dla różnych danych wejściowych nie jest wprost
porównywalny; gwarancja „nie gorzej” dotyczy planu bazowego ocenionego na tych samych danych.

`EvolutionaryGraphMerger` jest kontekstem wykonania, nie jest bezpieczny wątkowo; twórz nową instancję
dla każdego niezależnego uruchomienia.

## Tryb ciągły: `ContinuousGraphMerger`

Gdy dane napływają na bieżąco (roboty ciągle przesyłają mapy), nie musisz sam pisać pętli
`merge` → `improve` → `improve`… `ContinuousGraphMerger` w każdym cyklu pobiera migawkę danych,
ulepsza poprzedni najlepszy plan i publikuje wynik.

```java
try (ContinuousGraphMerger<String, String> merger = new ContinuousGraphMerger<>(
        () -> new GraphMergeSnapshot<>(
                revision(), Directedness.UNDIRECTED,   // pełny konstruktor działa też dla 0 grafów
                currentGraphs(), vertexSimilarity, edgeSimilarity),
        update -> System.out.printf("cycle %d, fitness %.3f%n",
                update.cycle(), update.bestFitness().total()),
        EvolutionConfig.builder().maxGenerations(20).build(),
        Duration.ofMillis(100),            // przerwa między cyklami
        Throwable::printStackTrace)) {     // błąd w cyklu nie zatrzymuje pętli
    merger.start();                        // wątek w tle; run() działa w bieżącym wątku
    // ...
}                                          // close() zatrzymuje pętlę
```

- Dostawca migawek może w każdym cyklu zwrócić inne grafy, inną ich liczbę i nowe funkcje
  podobieństwa. W obrębie jednego cyklu dane są stałe.
- Dla 0 lub 1 grafu wynik jest trywialny i algorytm się nie uruchamia. `GraphMergeSnapshot.of(...)`
  odczytuje kierunkowość z pierwszego grafu, więc dla pustej listy rzuca wyjątek; jeśli lista może
  być pusta, użyj pełnego konstruktora, jak wyżej.
- Obowiązuje ta sama zasada co przy `improve`: każde źródło musi zachować swoją pozycję na liście
  grafów między cyklami.
- Listener jest wywoływany synchronicznie, więc wolny listener spowalnia cykle (to celowe
  ograniczenie tempa). Ostatni wynik jest też dostępny przez `latestUpdate()`.
- Krótkie cykle (`maxGenerations` rzędu dziesiątek) sprawdzają się lepiej niż długie, bo wynik
  szybciej reaguje na zmiany danych, a postęp i tak się kumuluje między cyklami.

**Którego API użyć?**

- jednorazowe scalenie znanego zestawu grafów: `mergeGraphs`;
- sam sterujesz momentem przeliczenia (np. na żądanie z API) i przechowujesz poprzedni plan:
  `new EvolutionaryGraphMerger<>(…).improve(previousPlan)`;
- dane zmieniają się ciągle i chcesz stale aktualny wynik: `ContinuousGraphMerger`.

## Budowanie i testy

```bash
mvn test
```

Przykłady z tego README są sprawdzane w `src/test/java/dev/graphmerge/ReadmeExampleTest.java`.
