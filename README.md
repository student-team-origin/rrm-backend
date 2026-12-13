# rrm-backend

API REST pentru **Research Resource Manager**: o platformă centralizată pentru gestionarea și rezervarea resurselor de cercetare (echipamente speciale, roboți educaționali, spații de laborator).

Funcționalități principale:
- **rezervări fără suprapuneri**: hard lock tranzacțional, inclusiv timpul tehnic de pregătire;
- **aprobare pe 2 niveluri**: Coordonator Grant, apoi Responsabil Laborator;
- **check-in** cu auto-anulare;
- **notificări** și **rapoarte** de utilizare pe granturi.

> Interfața web se află în [rrm-frontend](https://github.com/student-team-origin/rrm-frontend).

## Tehnologii

| Categorie | Tehnologie |
|---|---|
| Limbaj | Java 21 |
| Framework | Spring Boot 4.1 (Web MVC, Security, Data JPA, Validation), Lombok |
| Bază de date | PostgreSQL 16+ + Flyway (migrări) |
| Autentificare | JWT, 2FA (TOTP / cod pe e-mail), RBAC |
| Build | Maven (wrapper `./mvnw`) |
| Testare | JUnit 5, Mockito |
| Calitate cod | Spotless (google-java-format), Checkstyle |

## Cerințe
- JDK 21 sau mai nou (proiectul se compilează pentru Java 21)
- PostgreSQL 16 sau mai nou: [Postgres.app](https://postgresapp.com/) pe macOS, instalarea oficială pe Windows/Linux, sau Docker
- Maven nu trebuie instalat — se folosește wrapper-ul `./mvnw` (pe Windows `mvnw.cmd`)

## Clonare

Contractul API este inclus ca submodul git (`api-contract/`), deci clonarea se face cu:
```bash
git clone --recurse-submodules https://github.com/student-team-origin/rrm-backend.git
```
Dacă ai clonat deja fără submodule:
```bash
git submodule update --init
```
După fiecare `git pull`, rulează și `git submodule update`.

## Pornire rapidă

Aplicația completă are 3 componente, pornite în ordinea: **PostgreSQL → backend → [frontend](https://github.com/student-team-origin/rrm-frontend#pornire-rapidă)**.

1. **Baza de date** (o singură dată). Alege una dintre variante:
   - cu Docker, din rădăcina acestui repo:
     ```bash
     docker compose up -d
     ```
   - cu un PostgreSQL instalat local (Postgres.app, instalarea oficială etc.):
     ```bash
     psql -d postgres -c "CREATE ROLE rrm LOGIN PASSWORD 'rrm';"
     psql -d postgres -c "CREATE DATABASE rrm_dev OWNER rrm;"
     ```
2. **Backend-ul:**
   ```bash
   ./mvnw spring-boot:run
   ```
   Flyway creează tabelele și încarcă datele de test la prima pornire. Pornirea s-a încheiat când în consolă apare `Started RrmBackendApplication`.
   Comanda pornește aplicația cu profilul `dev` (`application-dev.yml`), care conține secretul JWT pentru dezvoltare. **Din IntelliJ:** în configurația de rulare a `RrmBackendApplication` completează *Active profiles* cu `dev`; altfel pornirea eșuează cu `JWT_SECRET lipsește sau are mai puțin de 32 de octeți`.
3. **Verificare:**
   ```bash
   curl -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' -d '{"email":"andrei.popescu@student.usv.ro","parola":"parola123"}'
   ```
   Trebuie să întoarcă `twoFactorRequired: false` și `tokens.accessToken`. Toate celelalte endpoint-uri cer acest token în header-ul `Authorization: Bearer <token>`; fără el răspund cu 401. Sesiunea expiră după 60 de minute fără activitate sau la `POST /api/v1/auth/logout`. Indiferent de activitate, tokenul este valabil maximum 8 ore (`expiresIn` din răspunsul la login); după aceea se cere o autentificare nouă. Toate aceste cazuri întorc 401 (`SESIUNE_EXPIRATA` sau `TOKEN_INVALID`), iar frontend-ul le tratează la fel: redirect la login.

   Utilizatorii din datele de test au parola `parola123`. Fără 2FA (primesc tokenul direct): `andrei.popescu@student.usv.ro`, `stefan.rusu@student.usv.ro` (studenți), `elena.marin@usv.ro` (coordonator de grant).
4. **Frontend-ul:** vezi [Pornire rapidă în rrm-frontend](https://github.com/student-team-origin/rrm-frontend#pornire-rapidă).

Probleme frecvente:
- `Connection refused` la pornire: PostgreSQL nu rulează (pornește Postgres.app sau `docker compose up -d`).
- `Port 8080 was already in use`: un backend pornit anterior rulează încă; oprește-l sau pornește cu `PORT=8081 ./mvnw spring-boot:run` (atunci schimbă și proxy-ul din `vite.config.ts` al frontend-ului).

Valorile implicite (din `application.yml`) se potrivesc cu pașii de mai sus. Dacă baza ta e configurată altfel, le suprascrii prin variabile de mediu:

| Variabilă | Implicit |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/rrm_dev` |
| `DB_USER` / `DB_PASSWORD` | `rrm` / `rrm` |
| `PORT` | `8080` |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` (frontend-ul Vite) |
| `JWT_SECRET` | **obligatoriu**, minimum 32 de caractere; doar profilul `dev` are o valoare implicită |

### Rezervare demo cu două aprobări

1. Intră ca `andrei.popescu@student.usv.ro` și rezervă un interval liber la **Osciloscop Rigol DS1054**. Alege grantul **ERASMUS-DIGILAB**. Contul lui Andrei este membru și în **PN-III-P4-2026**.
2. Intră ca `elena.marin@usv.ro` și aprobă cererea din pagina **Aprobări**. Cererea trece în starea **Așteaptă laboratorul**.
3. Intră ca `ana.rusu@usv.ro`. Alege **Trimite codul pe e-mail**, preia codul din [Mailpit](http://localhost:8025) după ce ai pornit serviciul conform secțiunii de notificări locale și finalizează autentificarea. Aprobă cererea din pagina **Aprobări**.
4. Revino în contul lui Andrei și verifică starea **Aprobată** în **Rezervările mele**.

## Baza de date

Schema este gestionată de Flyway, prin fișierele din `src/main/resources/db/migration/`:

| Migrare | Conținut |
|---|---|
| `V1__schema.sql` | Tabelele, constrângerile (inclusiv hard lock-ul rezervărilor), triggerul pentru timpul de pregătire, indecșii și view-ul `v_sold_grant` |
| `V2__date_test.sql` | Date de test: utilizatori (parola tuturor: `parola123`), granturi, 2 laboratoare, 4 categorii, 6 resurse, 7 rezervări relative la ziua curentă |
| `V7__membru_demo_erasmus.sql` | Îl adaugă pe Andrei și la ERASMUS-DIGILAB pentru fluxul demo |

- O schimbare de schemă se face **doar printr-o migrare nouă** (`V3__descriere.sql`). Migrările ajunse pe `main` nu se modifică.
- Pentru a reseta baza locală la datele de test (de exemplu înainte de demo), **oprește întâi backend-ul** (altfel `DROP DATABASE` eșuează pentru că baza e în uz), apoi:
  ```bash
  psql -d postgres -c "DROP DATABASE rrm_dev;" -c "CREATE DATABASE rrm_dev OWNER rrm;"
  ```
  Cu Docker: `docker compose down -v && docker compose up -d`.
  La următoarea pornire, Flyway aplică din nou toate migrările.

## Comenzi

| Comandă | Ce face |
|---|---|
| `./mvnw spring-boot:run` | Pornește API-ul |
| `./mvnw test` | Rulează testele |
| `./mvnw spotless:apply` | Formatează codul după Google Java Style |
| `./mvnw verify` | Build + teste + Spotless check + Checkstyle (obligatoriu înainte de PR; are nevoie de baza de date pornită) |

## Structura proiectului
```
src/main/java/ro/usv/rrm/
├── common/
│   ├── config/      RrmProperties (setările rrm.*), WebConfig (prefix /api/v1), SecurityConfig
│   ├── error/       ApiError, ApiException, GlobalExceptionHandler
│   └── web/         PageResponse (răspuns paginat)
├── auth/  user/  grant/  laboratory/  resource/      (module de domeniu)
├── reservation/  approval/  notification/  report/
└── scheduler/
src/main/resources/
├── application.yml
└── db/migration/        V1__schema.sql, V2__...
config/checkstyle/       excepțiile echipei de la google_checks.xml
api-contract/            submodul git → rrm-api-contract (openapi.yaml)
```
Fiecare modul de domeniu are straturile Controller → Service → Repository, conform diagramei de componente. Modulele se adaugă pe măsură ce sunt implementate.

## Documentație API
Specificația OpenAPI se află în repository-ul separat [rrm-api-contract](https://github.com/student-team-origin/rrm-api-contract), inclus aici ca submodul la `api-contract/openapi.yaml`. Același submodul este folosit de frontend pentru a-și genera tipurile TypeScript. Contractul se modifică doar prin PR în `rrm-api-contract`.

## Contribuție
- Fiecare modificare pornește de la un tichet Jira (`TO-<nr>`).
- Ramurile au forma `feature/TO-<nr>-descriere`. Nu se face push direct pe `main`.
- Commit-urile au forma `feat(modul): TO-<nr> descriere`.
- PR-ul are nevoie de minim 1 aprobare și se integrează cu **Squash and merge**.
- Stilul de cod este [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html).

Regulile complete sunt în [`CLAUDE.md`](CLAUDE.md) și în pagina **Ghid de Dezvoltare** din Confluence.

## Echipa
Vladislav Shorodok · Tudor Baciu · Yaroslav Chernov · Erick

## Autentificare în doi pași

Pentru un cont cu 2FA activ, loginul emite un `challengeId` valabil cinci minute.
Verificarea acceptă un cod TOTP pentru conturile care au un secret Base32
configurat sau codul trimis la adresa contului prin
`POST /api/v1/auth/2fa/email-code`. Provocarea se consumă la prima verificare
reușită și se invalidează după cinci coduri incorecte.

Pentru e-mail, configurează `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT` și
`MAIL_FROM`. Pentru un server care cere autentificare și TLS, setează și
`SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, respectiv proprietățile SMTP
`mail.smtp.auth` și `mail.smtp.starttls.enable` prin configurația Spring Boot.
Poți folosi un server SMTP local de test pentru conturile din datele demo.

`POST /api/v1/auth/2fa/verify` emite sesiunea și, când
`tineMinteDispozitiv` este activ, returnează și `deviceToken`. La următoarea
autentificare, trimite acest token împreună cu parola. Tokenul este asociat
contului și expiră la cinci zile de la emitere.

## SSO cu Google Workspace (TO-35)

1. În Google Auth Platform, configurează aplicația OAuth și creează un client de tip **Web application**. Pentru un proiect extern aflat în **Testing**, adaugă contul instituțional în lista de utilizatori de test, dacă este necesar. O aplicație **Internal** este disponibilă în organizația Google Workspace care deține proiectul.
2. La **Authorized redirect URIs**, adaugă exact `http://localhost:5173/api/v1/auth/sso/callback`.
3. Configurează `GOOGLE_CLIENT_ID` și `GOOGLE_CLIENT_SECRET` în mediul backend-ului. Pornește PostgreSQL și rulează `SSO_COOKIE_SECURE=false ./mvnw -Dspring-boot.run.profiles=dev,sso spring-boot:run`. Setarea cookie-ului fără HTTPS este destinată exclusiv dezvoltării locale.
4. Din frontend rulează `VITE_SSO_ENABLED=true pnpm dev --strictPort`. Deschide `http://localhost:5173/login` și alege **Continuă cu Google (cont instituțional)**. Adresa Google trebuie să corespundă unui cont ResLab activ. Un cont ResLab cu 2FA activ parcurge verificarea locală înainte de emiterea JWT.

ResLab cere o adresă verificată și un domeniu Google Workspace confirmat prin claim-ul `hd`. Ambele domenii trebuie să fie în lista `usv.ro`, `student.usv.ro`, `eed.usv.ro`, `usm.ro`. Un domeniu din listă funcționează dacă instituția are contul respectiv în Google Workspace și permite aplicația. Rolurile și conturile vin din PostgreSQL. Callback-ul trimite un cod de unică folosință, valabil un minut și legat de cookie-ul temporar.

Pentru deploy, înregistrează URL-ul HTTPS exact și setează `SSO_REDIRECT_URI`. Servește rutele SSO la același origin ca frontend-ul. Configurează secretul doar în backend.

## Notificări locale cu Mailpit (TO-47)

Cu PostgreSQL din Docker, rulează `docker compose up -d db mailpit`. Cu Postgres.app, rulează doar `docker compose up -d mailpit`. Profilul `dev` folosește SMTP la `localhost:1025`. Deschide Mailpit la [localhost:8025](http://localhost:8025) pentru a vedea e-mailurile capturate.

Creează o rezervare de test, aprob-o ca responsabil de grant și verifică panoul din antet ca solicitant. În Mailpit apare același mesaj. O rezervare aprobată primește mementouri la pragurile de 24 de ore și o oră înainte de începere, verificate în fiecare minut. Notificările se salvează în baza de date. Dacă SMTP e indisponibil, mesajul rămâne vizibil în panou, iar livrarea eșuată se înregistrează în log.

În alte medii, configurează `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT` și `MAIL_FROM`. Pentru a opri verificarea periodică într-un mediu de test, setează `RRM_NOTIFICATIONS_REMINDER_CRON=-`.

## Administrarea utilizatorilor (TO-78)

Un Administrator Sistem poate invita utilizatori prin `POST /api/v1/users`, poate
actualiza contul prin `PATCH /api/v1/users/{id}` și poate înlocui rolurile prin
`PUT /api/v1/users/{id}/roles`. Dezactivarea revocă sesiunile existente.
Modificarea rolurilor se aplică la următoarea cerere autentificată.

În dezvoltare, pornește Mailpit conform instrucțiunilor TO-47. Caută invitația
ResLab în [Mailpit](http://localhost:8025). Parola inițială apare în e-mail și
este stocată în baza de date sub formă de hash. Dacă SMTP e configurat dar
livrarea eșuează după commit, contul rămâne creat și eroarea se înregistrează în log.
