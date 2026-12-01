"""Builds HushPath_Project_Documentation.pdf (Milestone 2 design documentation).

Run from anywhere:  python docs/report/build_report.py
Screenshots live in docs/report/images (real captures from the running app on the emulator).
"""
import os
from reportlab.lib import colors
from reportlab.lib.enums import TA_CENTER
from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.units import cm
from reportlab.graphics.shapes import Drawing, Rect, String, Line, Polygon
from reportlab.platypus import (BaseDocTemplate, Frame, PageTemplate, Paragraph, Spacer, Table, TableStyle,
                                Image, KeepTogether)

HERE = os.path.dirname(os.path.abspath(__file__))
IMG = os.path.join(HERE, "images")
OUT = os.path.join(HERE, "HushPath_Project_Documentation.pdf")

BLUE = colors.HexColor("#2B5C8A")
LIGHT = colors.HexColor("#E8EDF2")
MID = colors.HexColor("#C9D3DE")
GREY = colors.HexColor("#5B6570")
INK = colors.HexColor("#1B2530")

body = ParagraphStyle("body", fontName="Helvetica", fontSize=8.8, leading=11.4, textColor=INK, spaceAfter=3.5)
small = ParagraphStyle("small", parent=body, fontSize=7.6, leading=9.6, textColor=GREY, spaceAfter=0)
cap = ParagraphStyle("cap", parent=small, alignment=TA_CENTER, spaceBefore=2)
cell = ParagraphStyle("cell", parent=body, fontSize=7.8, leading=9.6, spaceAfter=0)
cellb = ParagraphStyle("cellb", parent=cell, fontName="Helvetica-Bold", textColor=BLUE)
h1 = ParagraphStyle("h1", fontName="Helvetica-Bold", fontSize=12.5, leading=15, textColor=BLUE, spaceBefore=8, spaceAfter=3)
h2 = ParagraphStyle("h2", fontName="Helvetica-Bold", fontSize=9.2, leading=11.5, textColor=BLUE, spaceBefore=3.5, spaceAfter=1)
title = ParagraphStyle("title", fontName="Helvetica-Bold", fontSize=24, leading=28, textColor=BLUE, alignment=TA_CENTER)
sub = ParagraphStyle("sub", parent=body, alignment=TA_CENTER, textColor=GREY, fontSize=9.5, spaceAfter=1)
bullet = ParagraphStyle("bullet", parent=body, leftIndent=11, bulletIndent=2, spaceAfter=1.5)


def P(t, s=body):
    return Paragraph(t, s)


def B(t):
    return Paragraph(t, bullet, bulletText="•")


def H1(t):
    return Paragraph(t, h1)


def H2(t):
    return Paragraph(t, h2)


def shot(name, w):
    from PIL import Image as PI
    iw, ih = PI.open(os.path.join(IMG, name)).size
    return Image(os.path.join(IMG, name), width=w, height=w * ih / iw)


def footer(canvas, doc):
    canvas.saveState()
    canvas.setFont("Helvetica", 7.5)
    canvas.setFillColor(GREY)
    canvas.drawCentredString(A4[0] / 2, 0.9 * cm, "HushPath – Project Documentation  |  %d" % doc.page)
    canvas.restoreState()


# ---------- architecture diagram ----------
def arrow(d, x1, y1, x2, y2, both=False):
    d.add(Line(x1, y1, x2, y2, strokeColor=GREY, strokeWidth=1))

    def head(x, y, fx, fy):
        import math
        a = math.atan2(y - fy, x - fx)
        L, W = 6, 2.6
        bx, by = x - L * math.cos(a), y - L * math.sin(a)
        d.add(Polygon([x, y, bx - W * math.sin(a), by + W * math.cos(a), bx + W * math.sin(a), by - W * math.cos(a)],
                      fillColor=GREY, strokeColor=GREY))
    head(x2, y2, x1, y1)
    if both:
        head(x1, y1, x2, y2)


def box(d, x, y, w, h, head_txt, lines, fill=LIGHT, stroke=BLUE):
    d.add(Rect(x, y, w, h, rx=5, ry=5, fillColor=fill, strokeColor=stroke, strokeWidth=1))
    d.add(String(x + w / 2, y + h - 11.5, head_txt, fontName="Helvetica-Bold", fontSize=8.2, fillColor=BLUE, textAnchor="middle"))
    for i, t in enumerate(lines):
        d.add(String(x + w / 2, y + h - 22.5 - i * 8.6, t, fontName="Helvetica", fontSize=6.8, fillColor=INK, textAnchor="middle"))


def label(d, x, y, t, anchor="middle"):
    d.add(String(x, y, t, fontName="Helvetica-Oblique", fontSize=6.6, fillColor=GREY, textAnchor=anchor))


def architecture():
    d = Drawing(505, 158)
    box(d, 0, 112, 122, 44, "Google Routes API", ["walking alternatives for", "the trip (paths, time)"])
    box(d, 0, 4, 122, 78, "Android app", ["Kotlin, Jetpack Compose", "ViewModel + StateFlow", "Room (local storage)", "GPS + step counter"])
    box(d, 192, 30, 135, 100, "HushPath backend (Ktor)", ["POST /routes/compare: scoring", "accounts (BCrypt + JWT)", "friends, shared walks, feed", "GraphHopper: extra routes", "feed scheduler (ingest)"])
    box(d, 397, 92, 108, 56, "Database", ["H2 / PostgreSQL", "street cells, venues,", "hour-of-week profiles"])
    box(d, 397, 0, 108, 78, "Open data feeds", ["OpenStreetMap (Overpass)", "NTA GTFS timetables", "DCC SCATS + pedestrian", "Sonitus noise / air", "EPA industry, Open-Meteo"], fill=colors.white)
    arrow(d, 61, 83, 61, 111, both=True)
    label(d, 66, 94, "1 routes", "start")
    arrow(d, 123, 52, 191, 70, both=True)
    label(d, 157, 33, "2 candidates +", "middle")
    label(d, 157, 25, "options / scores", "middle")
    arrow(d, 328, 100, 396, 112, both=True)
    label(d, 362, 90, "3 signals", "middle")
    arrow(d, 451, 79, 451, 91)
    label(d, 456, 82, "4 refresh", "start")
    return d


# ---------- document ----------
doc = BaseDocTemplate(OUT, pagesize=A4, leftMargin=1.6 * cm, rightMargin=1.6 * cm, topMargin=1.4 * cm, bottomMargin=1.5 * cm,
                      title="HushPath – Project Documentation", author="Jake O'Reilly, Yusuph Darbo")
frame = Frame(doc.leftMargin, doc.bottomMargin, doc.width, doc.height, id="f", leftPadding=0, rightPadding=0, topPadding=0, bottomPadding=0)
doc.addPageTemplates([PageTemplate(id="p", frames=[frame], onPage=footer)])
W = doc.width

S = []
S += [P("HushPath", title),
      P("Project Documentation: a quiet-route walking planner for people with sensory processing disorder", sub),
      P("Jake O'Reilly (C24321986) • Yusuph Darbo (C24358551) • Group 26 • CMPU3026 Mobile Software Development • Dec 2026", ParagraphStyle("s2", parent=sub, fontSize=8.6)),
      P("github.com/TU856-MSD-26/Group26_MSD_Project", sub), Spacer(1, 2)]

# 1 -----------------------------------------------------------------
S += [H1("1. High-Level Description"),
      P("HushPath is an Android walking planner for Dublin, written in Kotlin with Jetpack Compose. It is designed for people with "
        "sensory processing disorder (SPD), and for anyone who wants to avoid crowds, loud roads and roadworks. Mainstream map apps "
        "optimise for time and distance. For someone overwhelmed by crowds, traffic noise or construction, the fastest route is often "
        "the worst one, and nothing explains why a street is unpleasant."),
      P("The user chooses a destination and HushPath returns the <b>recommended quiet route beside the shortest route</b>. Each route "
        "has a <b>quiet score out of 100</b>, a <b>short score</b> (how close it is to the shortest length), a <b>confidence</b> figure "
        "(how much of the scoring is backed by data), and its exact time and distance. The user stays in control: an <i>Extra time "
        "allowed</i> slider caps the detour (up to 2.0x the shortest time), and a <i>sensory profile</i> (avoid steps, lit streets, "
        "prefer parks, avoid busy places) personalises the result. A live walk screen then tracks the user with GPS and the step counter, "
        "detects when they leave the route, and re-routes. A guest can use everything above; an account adds saved places, walk history "
        "and friends who can share walks. The app is available in English and Irish (Gaeilge), with a dark theme."),
      P("<b>Added value.</b> The score comes from real city data processed on a backend: noise, traffic, pedestrian counts, roadworks, "
        "nightlife, green space, air quality and industry. HushPath never invents a value. If a data source has nothing for a street, "
        "that source is left out and the confidence figure falls, instead of a stand-in number being shown as fact."),
      Spacer(1, 2)]

req = [
    [P("Module requirement", cellb), P("How HushPath meets it", cellb)],
    [P("Navigation with shared data", cell), P("Single-activity Compose Navigation, 9 destinations. One <font face='Courier'>PlanViewModel</font> is shared by Home, Route Compare and Active Walk, so the destination, detour, sensory options and chosen route carry across without re-entry.", cell)],
    [P("Local database (Room)", cell), P("Six entities (users, saved places, friends, shared walks, preferences, walk history) with DAOs; history feeds the weekly chart.", cell)],
    [P("Multiple sensors", cell), P("GPS (position, distance, off-route detection) and the hardware step counter (steps), run by a foreground service.", cell)],
    [P("Dark mode, accessibility", cell), P("Light / dark / follow-system theme; content descriptions; scalable text; large buttons; routes differ by line style, not only colour.", cell)],
    [P("State management", cell), P("ViewModel + StateFlow; the route screen exposes a sealed state (Loading, Success, Empty, Error).", cell)],
    [P("Notification, security, performance", cell), P("Walk-tracking notification; BCrypt password hashing and JWT; input validation on the server; hashing and route generation off the request threads; a 5-minute route cache.", cell)],
    [P("Multilanguage", cell), P("English (<font face='Courier'>values/strings.xml</font>) and Irish (<font face='Courier'>values-ga</font>), switchable in Settings.", cell)],
]
t = Table(req, colWidths=[3.9 * cm, W - 3.9 * cm], repeatRows=1)
t.setStyle(TableStyle([("BACKGROUND", (0, 0), (-1, 0), MID), ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, LIGHT]),
                       ("VALIGN", (0, 0), (-1, -1), "TOP"), ("TOPPADDING", (0, 0), (-1, -1), 2), ("BOTTOMPADDING", (0, 0), (-1, -1), 2),
                       ("LINEBELOW", (0, 0), (-1, -1), 0.25, MID)]))
S += [t]

# 2 -----------------------------------------------------------------
iw = 4.15 * cm
caps = ["(a) Home", "(b) Route comparison", "(c) Live walk", "(d) Settings"]
shots = ["home.jpg", "compare.jpg", "walk.jpg", "settings.jpg"]
fig1 = Table([[shot(s, iw) for s in shots], [P(c, cap) for c in caps]], colWidths=[W / 4] * 4)
fig1.setStyle(TableStyle([("ALIGN", (0, 0), (-1, -1), "CENTER"), ("VALIGN", (0, 0), (-1, -1), "TOP"),
                          ("LEFTPADDING", (0, 0), (-1, -1), 1), ("RIGHTPADDING", (0, 0), (-1, -1), 1), ("TOPPADDING", (0, 0), (-1, -1), 0)]))

S += [H1("2. Screens and Interface Design"),
      fig1,
      P("Figure 1: The main screens as built (Dublin, from the current location to Phibsborough). Screenshots are from the running app.", cap),
      Spacer(1, 3),
      H2("Navigation"),
      P("The core journey is a straight line of three screens: <b>Home → Route comparison → Live walk</b>. Secondary areas (Friends &amp; "
        "Requests, Friend Activity Feed, Walk history, Settings) sit in a <b>side drawer</b> opened from a single button over the map. "
        "This keeps the planning screen a full-screen map with no permanent bars, which gives the controls the most room and shows "
        "the user only one task at a time, important for people who are easily overloaded. The login screen offers <i>Continue as "
        "guest</i>, so the core feature is never behind a sign-up wall; features that need an account explain that when a guest opens them."),
      H2("Widget layout and position"),
      B("<b>Home (a):</b> the destination field and the <i>Find quiet route</i> button are in a bottom sheet in thumb reach. The "
        "slider and the four sensory checkboxes share one card, so what shapes the route is visible together. The slider has "
        "labelled ends (<i>Shortest</i>, <i>2.0x</i>) and a live label (<i>Up to 1.5x</i>); the line above shows the resulting walking time."),
      B("<b>Route comparison (b):</b> the map is on top, a legend below it names the line styles, and two equal cards sit side "
        "by side so the quiet and shortest routes can be compared at a glance. The recommended card is tinted and carries a tick, "
        "so it is not told apart by colour alone. A single line states the price of quiet (<i>+3 min, +0.3 km</i>); <i>Start walk</i> is the one primary action."),
      B("<b>Live walk (c):</b> the instruction banner is at the top where the eye lands; the route fills the middle; steps and time "
        "left are two large tiles; <i>Reroute</i> and <i>Stop walk</i> are big buttons at the bottom for one-handed use. Stop walk "
        "asks for confirmation so a stray tap cannot end a walk."),
      B("<b>Settings (d):</b> grouped cards (account, sensory profile, appearance and language, saved places) with section headings "
        "in the brand colour, switches for on/off choices and radio buttons for exclusive ones."),
      Spacer(1, 3)]

iw2 = 3.9 * cm
fig2 = Table([[shot("compare_ga_dark.jpg", iw2), shot("stopdialog.jpg", iw2),
               P("<b>Accessibility and language.</b> The same comparison screen in the dark theme and in Irish (left): every label, "
                 "including the legend and the route summary, is translated, and the layout survives longer Irish text. "
                 "The confirmation dialog (middle) uses a high-contrast red action. The palette is a calm blue-grey with generous "
                 "spacing and few simultaneous elements, chosen to reduce sensory load. Headings are 18sp against 16sp body text and "
                 "all text is in sp, so it follows the system font size.", cell)],
              [P("(e) Dark + Gaeilge", cap), P("(f) Stop confirmation", cap), ""]],
             colWidths=[iw2 + 0.3 * cm, iw2 + 0.3 * cm, W - 2 * (iw2 + 0.3 * cm)])
fig2.setStyle(TableStyle([("VALIGN", (0, 0), (-1, 0), "MIDDLE"), ("VALIGN", (0, 1), (-1, 1), "TOP"), ("ALIGN", (0, 0), (1, -1), "CENTER"),
                          ("LEFTPADDING", (0, 0), (-1, -1), 2), ("RIGHTPADDING", (0, 0), (-1, -1), 4)]))
S += [fig2]

# wireframes
S += [H2("From wireframes to the final design"),
      Image(os.path.join(IMG, "wireframes.png"), width=15.6 * cm, height=15.6 * cm * 1603 / 3214),
      P("Figure 2: Milestone 1 wireframes (Search, Route Compare, Live Walk, History &amp; settings).", cap),
      P("The wireframes fixed the three-screen flow and the pairing of two route cards with a primary action, and those survived. "
        "Building on a real map changed four things: (1) the bottom navigation bar became a drawer so Home could be a full-screen map; "
        "(2) the search box and filters moved into a bottom sheet over that map; (3) the comparison cards gained a confidence figure "
        "and a short score, and the explanatory bullets drawn in the wireframe were not built; (4) History and Settings became "
        "separate screens. We keep the wireframes here to show that evolution, and the screenshots above document the finished interface."),
      ]

# 3 -----------------------------------------------------------------
S += [H1("3. Architecture and Code Structure"),
      KeepTogether([architecture(),
                    P("Figure 3: Google supplies candidate walking routes; the backend judges them against stored city data. Numbers show "
                      "the order of a request.", cap)]),
      Spacer(1, 3),
      P("<b>How a route is chosen.</b> The app asks Google for walking alternatives and posts them to <font face='Courier'>/routes/compare</font> "
        "with the detour cap and sensory options. The backend may add routes of its own from a GraphHopper street graph, timed at the same "
        "walking pace so that \"extra minutes\" is comparable. Each route is sampled every 25 m and every sample is scored from eight weighted "
        "groups: <b>noise 25, traffic 15, crowds 15, works 10, nightlife 10, green space 10, air 10, industry and weather 5</b>. Groups with no "
        "data are dropped and the rest share the weight; values that are only typical for that hour of the week count half towards "
        "confidence. The route score is <b>0.7 x the average + 0.3 x the worst 200 m</b>, so one awful stretch cannot hide in an average. "
        "\"Prefer parks\" and \"avoid busy places\" double the matching group weights; \"lit streets\" and \"avoid steps\" are hard filters, "
        "and when no route within the cap passes them the app says so with a notice instead of silently ignoring the choice."),
      ]

code = [
    [P("Component", cellb), P("What it does (main functions and data structures)", cellb)],
    [P("<font face='Courier'>PlanViewModel</font>", cell), P("Holds origin, destination, detour, sensory options and the chosen route; <font face='Courier'>compare()</font> runs the request and publishes a <font face='Courier'>RouteCompareUiState</font> (sealed: Loading, Success, Empty, Error) through StateFlow.", cell)],
    [P("<font face='Courier'>BackendRouteRepository</font>", cell), P("Gets Google routes (<font face='Courier'>GoogleRoutesClient</font>, <font face='Courier'>PolylineDecoder</font>), keeps them 5 minutes so slider changes need no new Google call, posts them for scoring, and maps the answer to <font face='Courier'>RouteComparison</font>; shows routes unscored if the server has no data.", cell)],
    [P("<font face='Courier'>WalkTracker</font>, <font face='Courier'>WalkTrackingService</font>", cell), P("<font face='Courier'>onFix()</font> keeps only fixes with accuracy under 30 m, over 3 m of movement and under 8 m/s, and sums the distance; <font face='Courier'>onStepCounter()</font> turns the sensor total into steps. The foreground service keeps tracking with the screen off and shows the notification.", cell)],
    [P("<font face='Courier'>ActiveWalkViewModel</font>, <font face='Courier'>locateOnRoute()</font>", cell), P("Projects the position onto the route polyline to get metres along and metres off. Two fixes in a row over 40 m off start a reroute, at most one every 30 s.", cell)],
    [P("Room database", cell), P("Entities for users, saved places, friends, shared walks, preferences and walk history; DAOs expose Flows. The weekly chart and totals are computed from walk history.", cell)],
    [P("<font face='Courier'>RouteScoringEngine</font>", cell), P("<font face='Courier'>compare()</font> samples each candidate (list of points) every 25 m, scores samples via <font face='Courier'>SampleScoring</font>, combines them (0.7 mean + 0.3 worst stretch), applies the cap and filters, and returns <font face='Courier'>ScoredRouteDto</font>s with quiet, short and confidence scores and an optional <font face='Courier'>RouteNotice</font>.", cell)],
    [P("<font face='Courier'>DbSignalSource</font>, feeds", cell), P("Looks up the inputs at a point and time of the week from grid-cell tables and 168-value hour-of-week profiles. Feed classes (OpenStreetMap, GTFS, SCATS, pedestrian counters, Sonitus, EPA register, Open-Meteo) refresh on their own schedule, replace each table in one transaction, retry on failure and record the outcome in <font face='Courier'>feed_status</font>.", cell)],
    [P("Ktor routes", cell), P("Register / login (BCrypt, JWT), preferences, friends (request, accept, remove), shared walks and the friend feed. <font face='Courier'>/routes/compare</font> needs no login so guests get the same scores.", cell)],
]
t2 = Table(code, colWidths=[4.7 * cm, W - 4.7 * cm], repeatRows=1)
t2.setStyle(TableStyle([("BACKGROUND", (0, 0), (-1, 0), MID), ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, LIGHT]),
                        ("VALIGN", (0, 0), (-1, -1), "TOP"), ("TOPPADDING", (0, 0), (-1, -1), 2), ("BOTTOMPADDING", (0, 0), (-1, -1), 2),
                        ("LINEBELOW", (0, 0), (-1, -1), 0.25, MID)]))
S += [t2]

# 4 -----------------------------------------------------------------
S += [H1("4. Key Design and Development Decisions"),
      P("Each decision records what we chose, why, and what it cost.")]

dec = [
    ("D1. Google supplies the route shapes; our backend supplies the judgement",
     "Our Milestone 1 plan was to route on the phone over a bundled Dublin street graph. The delivered design splits the work instead: "
     "Google already gives reliable pedestrian geometry and alternatives, so the app fetches those, and the backend decides which is quietest "
     "from city data that is large, spatial and refreshed on a schedule, which suits a database better than a phone. API credentials for the "
     "feeds also stay on the server. <i>Cost:</i> the app needs a connection, so the offline objective (O4) was not delivered."),
    ("D2. Honest scoring: no invented data",
     "Every value comes from a feed; none is hard-coded. A source with nothing nearby is left out and lowers the <i>confidence</i> figure; "
     "if no data covers the area, routes are shown unscored rather than given a made-up number. We chose this because a confident wrong score "
     "is worse than an admitted gap for an anxious user. <i>Cost:</i> scores in thinly covered areas look less decisive."),
    ("D3. A scoring model that is simple enough to explain",
     "Fixed weights, 25 m sampling and \"mean plus worst 200 m\" make every number traceable, and the worst-stretch term reflects how a "
     "sensory trigger actually feels: one loud block spoils a walk. Preferences change weights, while lit and step-free are hard filters "
     "with a stated notice when nothing qualifies. <i>Cost:</i> the weights are fixed by our specification, not clinically validated."),
    ("D4. Extra candidate routes from GraphHopper",
     "Google returns few alternatives, so the quiet route might not exist among them. The backend adds its own routes (and can avoid steps, "
     "which Google cannot) and times them at the same pace. It loads in the background and is optional: without it the app still works from "
     "Google's routes. <i>Cost:</i> one more component to run."),
    ("D5. Server holds the data; accounts are our own",
     "Seven open-data sources with different formats and schedules are fetched by one ingest job into one database, so the app talks to a "
     "single endpoint. Accounts use BCrypt hashes and JWTs in the same Ktor service as the scoring, and the guest path needs no account. "
     "Milestone 1 named Supabase for accounts; the delivered app does not use it. <i>Cost:</i> we maintain authentication ourselves."),
    ("D6. State management and responsiveness",
     "ViewModels with StateFlow and a sealed UI state force the loading, empty and error cases to be designed, not only success. Changing the "
     "slider or a checkbox re-scores the cached Google routes instead of calling Google again, so the result updates quickly. Hashing and "
     "route generation run off the request threads."),
    ("D7. Reliable walk tracking",
     "A foreground service with a notification keeps tracking when the screen is off. GPS fixes are filtered for accuracy, tiny jitter and "
     "impossible speed, and reroute needs two bad fixes in a row so one stray reading cannot send the user off course."),
    ("D8. Accessibility and language from day one",
     "Strings live in resource files with an Irish translation, theme and language are user choices stored locally, and the interface "
     "follows the accessibility points in section 2. Doing this early avoided retrofitting hard-coded text."),
]
dec.append(("D9. Testable logic and a feature-branch workflow",
     "Logic that decides things (route scoring, walk filtering, off-route detection, state holders, request validation) is kept in plain "
     "Kotlin classes apart from the UI, so it runs in fast JVM unit tests: about 370 test methods across the app and backend, plus a Room "
     "instrumented test. Work was done on feature branches and merged by pull request, which kept the history readable; both "
     "authors committed throughout, from 30 October to 1 December."))
for head, text in dec:
    S += [KeepTogether([H2(head), P(text)])]

# 5 -----------------------------------------------------------------
S += [H1("5. Limitations, Changes from Milestone 1, and Future Work"),
      B("<b>Delivered as planned:</b> quiet and shortest routes with scores, detour slider, sensory profile, live walk with off-route "
        "reroute and step count, saved places, walk history and weekly chart, friends and shared walks, English and Irish, dark theme."),
      B("<b>Changed:</b> routing is server-side rather than on the device, so there is no offline mode; Supabase was replaced by our own "
        "accounts; the explanation bullets became confidence and notices."),
      B("<b>Not yet built:</b> spoken directions and turn-by-turn text (the walk banner currently reads <i>Follow the route on the map</i>), "
        "haptic cues, best time to go, and community noise reports."),
      B("<b>Data limits:</b> pedestrian and traffic data are typical values for the hour of the week, not live; event data is not used yet; the Sonitus monitors need credentials. Coverage is Dublin only."),
      P("<b>Conclusion.</b> HushPath changes the question a map app asks, from \"what is the fastest way?\" to \"what is the calmest way I can "
        "afford?\". It answers with scores built only from real data, says how sure it is, and leaves the trade-off in the user's hands."),
      ]

doc.build(S)
print("wrote", OUT)
