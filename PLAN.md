# Prezzi carburanti: studio di fattibilità e piano operativo

Stato: versione 0.1.3. Sono disponibili mappa, dati giornalieri MIMIT, liste, dettagli, orari, preferiti e filtri. La scheda del distributore permette di verificare il prezzo sul portale MIMIT con cache di cinque minuti. Lo storico per stazione comprende estrazioni locali e import automatico di archivi trimestrali e copie giornaliere MIMIT. Restano da implementare prezzi live per area, avvisi, calcolo del risparmio e copertura europea.

La 0.1.1 verifica le colonne dei CSV e il numero di record distinti prima di confermare ogni tabella. Le soglie iniziali per i file nazionali sono 15 000 impianti e 30 000 prezzi. Un calo superiore al 10% rispetto ai dati locali annulla la transazione della tabella interessata. Se la copertura nazionale cambia, rivalutare queste soglie.

Le fonti sono state verificate con richieste reali il 13 dicembre 2026.

## 1. Obiettivo

Un'app Android con una mappa dei distributori e dei prezzi dei carburanti:

- dati ufficiali del Ministero delle Imprese e del Made in Italy (MIMIT, Osservaprezzi carburanti) per l'Italia;
- fonti ufficiali equivalenti per gli altri paesi europei dove esistono;
- ricerca del distributore più conveniente vicino a sé, dettagli della stazione, preferiti e avvisi di prezzo;
- stesso stile tecnico di SkyHere (vedi §5).

Nome provvisorio: **FuelHere** (`it.fuelhere.app`). Repository: `fuelhere`. Si possono cambiare entrambi prima della prima release.

## 2. Fonti

### 2.1 Italia (MIMIT)

| Fonte | Contenuto | Esito della prova | Note |
| --- | --- | --- | --- |
| `mimit.gov.it/images/exportCSV/anagrafica_impianti_attivi.csv` | Anagrafica di circa 23 000 impianti attivi: `idImpianto, Gestore, Bandiera, Tipo Impianto (Stradale/Autostradale), Nome, Indirizzo, Comune, Provincia, Latitudine, Longitudine` | 200, 3,6 MB | CSV separato da `\|`. La prima riga è `Estrazione del AAAA-MM-GG`. Alcuni campi contengono tabulazioni e spazi sporchi |
| `mimit.gov.it/images/exportCSV/prezzo_alle_8.csv` | Prezzi in vigore alle 8:00: `idImpianto, descCarburante, prezzo, isSelf, dtComu` | 200, 3,9 MB | Aggiornato una volta al giorno. `dtComu` è la data dell'ultima comunicazione del gestore e indica quanto è vecchio il prezzo |
| Archivio storico MIMIT (open data, file giornalieri per trimestre) | Serie storiche dei prezzi per impianto | Verificato sul terzo trimestre 2026 | Import su richiesta |
| Prezzi medi settimanali e regionali MIMIT | Medie nazionali e regionali per prodotto | Da verificare | Per confrontare un prezzo con la media |
| **API del sito ufficiale** `carburanti.mise.gov.it/ospzApi/search/zone` (POST `{"points":[{"lat","lng"}],"radius":km}`) | Impianti in un raggio, con prezzi **in tempo reale**, marchio, `insertDate` e distanza | 200, JSON corretto | Non documentata: è il backend del sito Osservaprezzi. Va usata con parsimonia, solo per l'area visibile o per una singola stazione, mai per scaricare tutta l'Italia |

Licenza degli open data MIMIT: IODL 2.0 (da confermare sulla pagina del dataset). Obbligo di attribuzione: "Fonte: MIMIT – Osservaprezzi carburanti".

### 2.2 Europa

| Paese | Fonte | Esito della prova | Accesso | Aggiornamento e note |
| --- | --- | --- | --- | --- |
| 🇫🇷 Francia | `data.economie.gouv.fr`, dataset `prix-des-carburants-en-france-flux-instantane-v2` (API Opendatasoft con filtri geografici) | 200 | Libero, Licence Ouverte 2.0 | Circa 10 minuti |
| 🇩🇪 Germania | Tankerkönig (dati MTS-K del Bundeskartellamt), `creativecommons.tankerkoenig.de/json/list.php` | 200 | Chiave gratuita, CC BY 4.0 | Tempo reale, raggio massimo 25 km |
| 🇪🇸 Spagna | [API MITECO](https://energia.serviciosmin.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/help) | Integrata sulla mappa e verificata a Madrid | Export nazionale pubblico | Circa 12 MB per aggiornamento. Il file non indica la data di comunicazione del prezzo del singolo impianto |
| 🇦🇹 Austria | E-Control Spritpreisrechner, `api.e-control.at/sprit/1.0/search/gas-stations/by-address` | 200 | Libero | Per legge restituisce solo i distributori più economici di una zona, circa 10, e non tutti |
| 🇵🇹 Portogallo | [DGEG](https://precoscombustiveis.dgeg.gov.pt/) | Integrato sulla mappa e verificato a Lisbona | API pubblica per carburante | Copertura del Portogallo continentale. Il feed include la data di aggiornamento del prezzo |
| 🇸🇮 Slovenia | [goriva.si tramite Pumperly](https://geiserx.github.io/Pumperly/data/fuel-sources/#slovenia) | Mappa integrata | GeoJSON pubblico senza chiave | Prezzi in euro per carburante, dati scaricati e salvati localmente per prodotto |
| 🇬🇧 Regno Unito | [Fuel Finder tramite Cheap Fuel Near Me](https://cheapfuelnearme.uk/api/) | Mappa integrata | JSON pubblico senza chiave, OGL v3.0 | Due pubblicazioni al giorno. Prezzi in pence al litro con data di comunicazione per carburante |
| 🇩🇰 Danimarca | API delle singole catene, tra cui [OK](https://www.ok.dk/globalassets/pdfer/diverse/offentlig-api-dokumentation.pdf), [Circle K e INGO](https://www.ingo.dk/vores-lave-priser/br%C3%A6ndstofpriser/api) | Feed OK integrato e provato a Copenaghen | OK pubblico. Circle K e INGO richiedono un contatto per l’accesso | Copertura iniziale della rete OK, con prezzi in DKK/l |
| 🇷🇴 Romania | [PretCarburant](https://pretcarburant.ro/api), servizio di terzi | Campione pubblico integrato sulla mappa | Fino a 150 record di prezzo e una richiesta settimanale per IP. L’accesso completo richiede una chiave | Prezzi in RON/l, cache persistente e copia iniziale del 13 dicembre 2026 con data di rilevazione per ogni prezzo |
| 🇬🇷 Grecia | FuelGR tramite [Pumperly](https://geiserx.github.io/Pumperly/data/fuel-sources/) | Mappa integrata | GeoJSON pubblico senza chiave | Prezzi indicativi. La fonte può ricorrere a medie regionali |
| 🇨🇾 Cipro | Osservatorio tramite [Pumperly](https://geiserx.github.io/Pumperly/data/fuel-sources/) | Mappa integrata | GeoJSON pubblico senza chiave | Disponibili dati del 30 ottobre 2026 alla verifica. I dati più vecchi di 7 giorni sono segnalati |
| Altri paesi europei | [Pumperly](https://geiserx.github.io/Pumperly/data/coverage/) | Germania, Croazia, Austria, Belgio, Paesi Bassi, Lussemburgo, Finlandia, Islanda, Moldova, Serbia, Svezia, Polonia, Cechia, Svizzera, Norvegia, Ungheria, Lituania, Bulgaria, Slovacchia, Lettonia, Estonia, Bosnia-Erzegovina, Macedonia del Nord e Turchia europea | GeoJSON pubblico senza chiave. Le condizioni di riuso dei dati ANWB vanno verificate prima di un rilascio pubblico | Copertura di carburanti e aggiornamento variano per paese. I dati più vecchi di 7 giorni sono segnalati |
| Altri paesi UE senza una fonte per stazione verificata | [Weekly Oil Bulletin](https://energy.ec.europa.eu/data-and-analysis/weekly-oil-bulletin_en) | Bollettino disponibile | Dati della Commissione europea | Medie settimanali nazionali |

### 2.3 Mappa

- Leaflet in WebView, con asset inclusi nell'app come in SkyHere (`assets/map/…`), e bridge JS↔Java tramite `addJavascriptInterface`.
- Raggruppamento dei marker: Leaflet.markercluster (MIT, incluso negli asset) oppure una griglia calcolata in Java che passa al JS solo i marker visibili. Con 23 000 punti serve uno dei due.
- Tile: `tile.openstreetmap.org` ha una policy d'uso restrittiva per le app. Vanno valutate alternative senza chiave, come OpenFreeMap (vettoriale) o tile raster OSM con attribuzione e cache locale, e va scelto una volta sola insieme a SkyHere.

## 3. Architettura dei dati

### Italia

1. **Base giornaliera**: l'app scarica i due CSV MIMIT circa 7,5 MB al giorno, con GET condizionale, solo se l'estrazione è più recente di quella in cache. Prevede un'opzione "solo Wi-Fi".
2. Legge i file in streaming e li salva in SQLite: tabelle `station` e `price`, più `price_history` limitata ai preferiti. Indice su `(lat, lon)` per interrogare il riquadro visibile. Le query sono del tipo `lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?`, sufficienti per questi volumi.
3. **Aggiornamento in tempo reale**: quando la mappa si ferma su un'area di raggio ≤ 10 km, o quando si apre una stazione, l'app interroga `ospzApi/search/zone` e sovrascrive i prezzi in memoria e in cache con quelli più recenti. Massimo una richiesta per area ogni 10 minuti.
4. **Preelaborazione facoltativa sul Raspberry Pi**: il Pi già attivo per INGV potrebbe convertire ogni giorno i CSV in un JSON compresso di circa 1 MB. È utile solo se il download dei CSV si rivela troppo pesante.

### Altri paesi

L’interfaccia `StationProvider` fornisce alla mappa stazioni e prezzi per un riquadro di coordinate. Il primo adapter, `FranceProvider`, usa il flusso ufficiale francese e lo conserva in memoria per dieci minuti. La mappa mostra la fonte nel popup e accetta ricerche di località in Italia e in Francia. Liste, preferiti, orari e storico restano legati ai dati MIMIT. `DenmarkProvider` aggiunge i prezzi della rete OK e la ricerca in Danimarca. Le viste con più valute mostrano i prezzi dei singoli impianti e sospendono medie, confronti e colori di fascia.

Per la chiave Tankerkönig: chiave dell'app nel `local.properties` del build e iniettata come `resValue`, mai nel repository. In alternativa, chiave personale nelle impostazioni.

## 4. Funzioni

### MVP (0.1), solo Italia

- **Mappa** centrata sulla posizione, con etichette di prezzo per il carburante scelto. Colori dal verde al rosso in base ai percentili dell'area visibile. Stradali e autostradali distinti.
- **Selettore del carburante**: Benzina, Gasolio, GPL, Metano, HVO, con modalità Self, Servito o "il più basso dei due".
- **Lista** delle stazioni visibili ordinate per prezzo o per distanza, con distanza in linea d'aria e marchio.
- **Dettaglio stazione**: marchio, gestore, indirizzo, tutti i prezzi self e servito, età di ogni prezzo ("aggiornato 3 giorni fa", con avviso se supera i 7 giorni), pulsante Naviga (Intent `geo:` o `google.navigation:`), condivisione.
- **Statistiche dell'area**: prezzo minimo, mediano e medio nell'area visibile per il carburante scelto.
- Temi, lingue inglese e italiano, aggiornamenti da GitHub Releases, schermata Informazioni con le fonti.

### 0.2

- **Preferiti** e **avvisi**: notifica quando un distributore preferito cambia prezzo o scende sotto una soglia. Usa un controllo periodico con JobScheduler, come in SkyHere.
- **Grafico storico** del prezzo di una stazione, dallo storico locale e dall'archivio MIMIT se disponibile, e confronto con la media regionale e nazionale.
- **Costo reale del rifornimento**: con capienza del serbatoio e consumo medio inseriti, l'app calcola il costo del pieno e il **risparmio netto** rispetto alla stazione più vicina, sottraendo il costo della deviazione (andata e ritorno × consumo × prezzo). È l'informazione che serve davvero per decidere se vale la pena spostarsi.
- Filtro per marchio, nascondi le pompe bianche o mostra solo quelle, nascondi le autostradali.

### 0.3: Europa

- Provider Francia, Germania, Spagna, Austria, Portogallo e Slovenia. Per i paesi senza dati, un riquadro con la media nazionale del Weekly Oil Bulletin.
- **Confronto tra paesi** per chi viaggia: prezzo medio al di là del confine più vicino, ad esempio Slovenia, Austria, Francia o Svizzera.
- Regno Unito solo dopo la registrazione a Fuel Finder e nel rispetto delle sue regole di presentazione.

### Idee successive

- **Lungo il percorso**: i distributori più economici entro X km da un tragitto. Il percorso si calcola con OSRM o Valhalla pubblici, che hanno limiti d'uso, oppure il tracciato si importa da un'app di navigazione.
- **Modalità autostrada**: le prossime aree di servizio sulla stessa autostrada, con prezzi e distanza.
- **Ricarica elettrica**: la Piattaforma Unica Nazionale (PUN) dei punti di ricarica pubblica dati aperti su colonnine e tariffe. È un'estensione naturale, da verificare.
- **Segnalazione di prezzi anomali**: evidenzia i prezzi fuori scala rispetto all'area, probabilmente errori di comunicazione del gestore.
- Widget con il prezzo minimo vicino a sé per il carburante scelto.

## 5. Stile tecnico (come SkyHere)

- Java 17, Android Gradle Plugin 8.7.3, `compileSdk 35`, `minSdk 26`, Groovy `build.gradle`.
- **Nessuna dipendenza AndroidX né Kotlin**: solo framework Android, `HttpURLConnection` (`net/HttpText` e `net/Background`) e `org.json`. Mappa con Leaflet in WebView come `maps/RadarActivity`. Firebase non serve.
- Layout XML più helper Java, Roboto incluso, risorse `values`, `values-it`, `values-night`.
- Build Debug con `.debug`, versione `x.y.z+<git sha>`, APK firmato `FuelHere.apk` su GitHub Releases, `update/GitHubUpdates`.
- Test JVM con fixture reali ridotte: estratti dei CSV MIMIT e risposte JSON di ogni provider.
- README in inglese con lo stesso schema di SkyHere.

### Struttura dei package

```
it/fuelhere/app/
  MainActivity, SettingsActivity, FuelTheme, FuelLanguage, PhoneLocation
  net/        HttpText, Background
  data/       Station, FuelPrice, FuelType, StationDatabase (SQLite), PriceStats
  providers/  StationProvider, ProviderRegistry, MimitCsv, MimitLive,
              FranceProvider, TankerkoenigProvider, SpainProvider, EControlProvider, DgegProvider, GorivaProvider
  map/        MapActivity, MapBridge (JS↔Java)          + assets/map/{index.html, map.js, leaflet…}
  dashboard/  NearbyList, StationDetails, TripCost
  notifications/ PriceAlertCheck, PriceAlertRule
  ui/         Formats, Views, Fonts, DisplayPreferences
  update/     GitHubUpdates
```

## 6. Piano operativo

| Fase | Contenuto | Uscita |
| --- | --- | --- |
| 0 | Scheletro Gradle copiato da SkyHere senza Firebase. Tema, lingue, posizione, GitHubUpdates, icona | App che si avvia, `./gradlew test` |
| 1 | `MimitCsv`: parser robusto (riga di intestazione, `\|`, tabulazioni, coordinate mancanti o a 0, decimali), `StationDatabase`, import giornaliero con cache | Test verdi sulle fixture, import completo in meno di 10 s su un telefono medio |
| 2 | Mappa Leaflet con raggruppamento, etichette di prezzo, selettore del carburante, bridge JS↔Java | Mappa navigabile con 23 000 impianti |
| 3 | Lista, dettaglio, statistiche dell'area, navigazione, `MimitLive` per i prezzi del giorno | **0.1.0**, prima release firmata |
| 4 | Preferiti, avvisi, storico, costo reale del rifornimento, filtri | **0.2.0** |
| 5 | Provider europei e Weekly Oil Bulletin | **0.3.0** |
| 6 | Percorso, autostrada, ricarica elettrica, widget | 0.4+ |

### Test da prevedere

- CSV MIMIT: righe con campi spezzati, tabulazioni nei nomi, coordinate invertite o fuori dall'Italia, prezzi a 0 o assurdi, più righe per lo stesso carburante (scegliere la più recente secondo `dtComu`).
- Normalizzazione dei carburanti tra provider: "Benzina", "Gasolio", "Blue Diesel", "HiQ Perform+" e "Gasolio Premium" vanno ricondotti alle categorie base, senza perdere l'etichetta originale.
- Percentili e colori dei prezzi con pochi impianti visibili.
- Regola degli avvisi: soglia, variazione, nessun duplicato.
- Parser di ogni provider europeo su una risposta reale salvata.

## 7. Rischi e mitigazioni

| Rischio | Probabilità | Mitigazione |
| --- | --- | --- |
| L'API `ospzApi` cambia o viene bloccata | Media | È solo un arricchimento: senza di essa resta la base CSV ufficiale del giorno |
| Gli URL dei CSV MIMIT cambiano (è già successo nel passaggio da MISE a MIMIT) | Bassa | URL configurabile e messaggio di errore chiaro |
| Prezzi non aggiornati dai gestori | Alta | Età del prezzo sempre visibile, filtro "solo prezzi degli ultimi N giorni" |
| Volume di 7,5 MB al giorno | Bassa | GET condizionale, solo Wi-Fi, oppure preelaborazione sul Pi |
| Servizio spagnolo intermittente | Alta | Cache dell'ultimo dato valido con data visibile |
| Policy delle tile OSM | Media | Cache delle tile, provider alternativo, attribuzione corretta |
| Regole di presentazione UK | — | Fuel Finder resta fuori dall'MVP. Prima di integrarlo vanno lette le condizioni |

## 8. Verdetto

**Molto fattibile.** L'Italia ha uno dei registri pubblici migliori d'Europa: anagrafica e prezzi giornalieri ufficiali con licenza aperta, più un endpoint in tempo reale funzionante. Francia, Germania, Spagna, Austria, Portogallo e Slovenia hanno fonti ufficiali gratuite e verificate (per la Spagna è stato verificato anche l’host attuale dell’API), quindi un'app che copre l'Europa occidentale e meridionale è realistica. Per i paesi UE senza un feed per singolo impianto verificato per FuelHere si possono usare le medie settimanali nazionali.
