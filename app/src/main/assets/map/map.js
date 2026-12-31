'use strict';

// The station map. Java (StationMap) owns the data: the page reports what the user sees through the
// FuelHere bridge and draws the stations or groups of stations it gets back.
let map;
let stations;
let groups;
let here;
// The markers drawn one by one, by station id, so their opening hours can be filled in as they arrive.
let pins = new Map();
// Whether stations declared closed are hidden, as the last data said.
let hideClosed = false;
let favoriteTexts = {};
let priceTexts = {};
let checkToken = 0;

function showLivePrice(id, token, text) {
    const pin = pins.get(id);
    if (!pin || !pin.check || pin.check.token !== token) return;
    pin.check.text = text;
    if (pin.marker.isPopupOpen()) pin.marker.setPopupContent(popup(pin.station));
}

function initialize(options) {
    document.documentElement.classList.toggle('dark', options.dark);
    document.documentElement.lang = options.language;
    setMapStyle(options.mapStyle, options.darkBasemap);
    map = L.map('map', {zoomControl: false, minZoom: 5, maxZoom: 19, zoomSnap: 0.5})
        .setView(options.center, options.zoom);
    // Bottom right, stacked above the app's location button (main_dashboard.xml), where the thumb reaches.
    L.control.zoom({position: 'bottomright'}).addTo(map);
    map.attributionControl.setPrefix(false);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        maxZoom: 19, className: 'basemap',
        attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
        referrerPolicy: 'strict-origin-when-cross-origin',
    }).addTo(map);
    groups = L.layerGroup().addTo(map);
    stations = L.layerGroup().addTo(map);
    if (options.location) setLocation(options.location[0], options.location[1], false);
    map.on('moveend', report);
    report();
}

function setMapStyle(style, darkBasemap) {
    document.documentElement.classList.toggle('dark-basemap', darkBasemap);
    for (const name of ['standard', 'soft', 'gray']) document.documentElement.classList.toggle('map-' + name, name === style);
}

function report() {
    const bounds = map.getBounds();
    FuelHere.viewport(bounds.getSouth(), bounds.getWest(), bounds.getNorth(), bounds.getEast(), map.getZoom());
}

function setLocation(latitude, longitude, center) {
    if (!here) {
        here = L.circleMarker([latitude, longitude], {radius: 7, weight: 3, color: '#fff', fillColor: '#2f6fde',
            fillOpacity: 1, interactive: false}).addTo(map);
    } else {
        here.setLatLng([latitude, longitude]);
    }
    if (center) map.setView([latitude, longitude], Math.max(map.getZoom(), 13));
}

// One station close up, for "show on map" in the lists.
function showStation(latitude, longitude) {
    map.setView([latitude, longitude], 16);
}

// Shows a place chosen by search, close enough to read the prices.
function centerOn(latitude, longitude) {
    map.setView([latitude, longitude], Math.max(map.getZoom(), 13));
}

function element(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text != null) node.textContent = text;
    return node;
}

// Groups are redrawn each time; station markers still in view are kept, so an open popup stays open
// while the map moves. A tap on the map closes it.
function showStations(data) {
    priceTexts = {history: data.history, check: data.checkPrice, loading: data.checking, cheapest: data.cheapestText};
    hideClosed = data.hideClosed;
    favoriteTexts = {on: data.favoriteOn, off: data.favoriteOff};
    markCheapest(data.stations);
    groups.clearLayers();
    for (const group of data.clusters) {
        const size = group.count >= 1000 ? 50 : group.count >= 100 ? 46 : 40;
        const html = element('div');
        html.append(element('b', null, group.countText));
        if (group.price) html.append(element('span', null, group.price));
        const icon = L.divIcon({className: 'cluster' + (group.shade != null ? ' shaded' : ''),
            html, iconSize: [size, size]});
        const marker = L.marker([group.lat, group.lng], {icon, keyboard: false}).addTo(groups)
            .on('click', () => map.setView([group.lat, group.lng], Math.min(map.getZoom() + 2, 17)));
        // The ring takes the color of the group's lowest price.
        if (group.shade != null) marker.getElement().style.setProperty('--price-shade', priceColor(group.shade));
    }
    const next = new Map();
    for (const station of data.stations) {
        const known = pins.get(station.id);
        if (known) {
            // Hours fetched since the last drawing are kept until the stored ones come with the data.
            if (!station.open && known.station.open) copyHours(known.station, station);
            const changed = JSON.stringify(known.station) !== JSON.stringify(station);
            if (known.station.selection !== station.selection ||
                known.station.dailyReported !== station.dailyReported) delete known.check;
            known.station = station;
            if (changed) {
                known.marker.setIcon(pinIcon(station));
                known.marker.setZIndexOffset(pinZIndex(station));
                if (known.marker.isPopupOpen()) known.marker.setPopupContent(popup(station));
            }
            next.set(station.id, known);
        } else {
            const pin = {station};
            pin.marker = L.marker([station.lat, station.lng], {icon: pinIcon(station), title: station.name,
                zIndexOffset: pinZIndex(station)})
                .addTo(stations).bindPopup(() => popup(pin.station), {maxWidth: 260, offset: [0, 0]});
            next.set(station.id, pin);
        }
    }
    const shown = new Set(data.stations.map(station => station.id));
    for (const [id, pin] of pins) {
        if (next.has(id)) continue;
        if (pin.marker.isPopupOpen()) {
            // Out of the data but still being read: keep it until its popup closes.
            next.set(id, pin);
            pin.marker.once('popupclose', () => {
                if (pins.get(id) === pin && !lastShown.has(id)) {
                    stations.removeLayer(pin.marker);
                    pins.delete(id);
                }
            });
        } else {
            stations.removeLayer(pin.marker);
        }
    }
    pins = next;
    lastShown = shown;
}

// Marks the stations on screen with the lowest compared price. The data also covers a margin around the
// view, so that stations at the edges do not pop in while panning; the margin does not count here.
function markCheapest(list) {
    const view = map.getBounds();
    const visible = list.filter(station => station.value != null && view.contains([station.lat, station.lng]));
    const lowest = Math.min(...visible.map(station => station.value));
    for (const station of list) {
        station.cheapest = station.value === lowest && view.contains([station.lat, station.lng]);
    }
}

const HOURS_KEYS = ['open', 'openText', 'hoursToday', 'services', 'phone'];
let lastShown = new Set();

function copyHours(from, to) {
    for (const key of HOURS_KEYS) if (from[key] != null) to[key] = from[key];
}

// A price's color from its shade, -1 cheapest to 1 priciest: green, orange at the average, red, blended in
// between. The three colors come from the theme.
function priceColor(shade) {
    const style = getComputedStyle(document.documentElement);
    const rgb = name => style.getPropertyValue(name).trim().match(/[0-9a-f]{2}/gi).map(hex => parseInt(hex, 16));
    const from = rgb('--price-average');
    const to = rgb(shade < 0 ? '--price-cheap' : '--price-dear');
    const t = Math.min(1, Math.abs(shade));
    return 'rgb(' + from.map((value, i) => Math.round(value + (to[i] - value) * t)).join(',') + ')';
}

// Only the price, with a tip at the station: the marker is anchored at the tip. Brand and opening hours are in
// the popup.
function pinZIndex(station) {
    return station.price == null ? -10000 : station.cheapest ? 10000 : 0;
}

function pinIcon(station) {
    if (station.price == null) {
        return L.divIcon({className: 'station-dot', iconSize: [20, 20], iconAnchor: [10, 10],
            popupAnchor: [0, -6]});
    }
    const pin = element('div', 'pin' + (station.highway ? ' highway' : ''));
    pin.classList.add(station.shade != null ? 'shaded' : 'suspect');
    // The price and the tip below it share the price's color.
    // The lowest on screen is always green, even when a group or a hidden station has a lower price.
    if (station.shade != null) {
        pin.style.setProperty('--price-shade', priceColor(station.cheapest ? -1 : station.shade));
    }
    // The lowest price in view stands out, with a tag above it.
    if (station.cheapest) {
        pin.classList.add('cheapest');
        pin.append(element('div', 'min-tag', priceTexts.cheapest));
    }
    pin.append(element('div', 'value', station.price), element('div', 'tip'));
    return L.divIcon({className: 'pin-anchor', html: pin, iconSize: [0, 0], iconAnchor: [0, 0], popupAnchor: [0, -31]});
}

// A station's opening hours arrived from the portal: light its marker and refresh an open popup.
function updateHours(info) {
    const pin = pins.get(info.id);
    if (!pin) return;
    if (hideClosed && info.open === 'closed' && !pin.marker.isPopupOpen()) {
        stations.removeLayer(pin.marker);
        pins.delete(info.id);
        return;
    }
    Object.assign(pin.station, info);
    pin.marker.setIcon(pinIcon(pin.station));
    if (pin.marker.isPopupOpen()) pin.marker.setPopupContent(popup(pin.station));
}

function priceAction(label, path) {
    const button = element('button', 'button outlined price-action');
    button.title = label;
    button.setAttribute('aria-label', label);
    const ns = 'http://www.w3.org/2000/svg';
    const icon = document.createElementNS(ns, 'svg');
    icon.setAttribute('viewBox', '0 0 24 24');
    icon.setAttribute('aria-hidden', 'true');
    const line = document.createElementNS(ns, 'path');
    line.setAttribute('d', path);
    icon.append(line);
    button.append(icon);
    return button;
}

function popup(station) {
    const box = element('div', 'sheet');
    box.append(element('div', 'popup-title', station.brand));
    if (station.name) box.append(element('div', 'popup-name', station.name));
    box.append(element('div', 'popup-muted', station.address));
    const price = element('div', 'popup-price');
    if (station.price != null) {
        price.append(element('span', 'popup-value', station.price + ' ' + station.unit));
        if (station.service) price.append(element('span', 'tag', station.service));
        box.append(price);
        if (station.reported) {
            const reported = element('div', 'popup-small', station.reported);
            if (station.age) reported.append(' · ', element('span', 'price-age ' + (station.ageTone || ''), station.age));
            box.append(reported);
        }
    } else {
        box.append(element('div', 'popup-small', station.noPrice));
    }
    const pin = pins.get(station.id);
    if (pin && station.mimit) {
        const check = priceAction(priceTexts.check, 'M20 5V11H14 M20 11A8 8 0 1 0 19 16');
        check.disabled = !!pin.check && pin.check.text === undefined;
        const status = element('div', 'popup-small', pin.check ? pin.check.text ?? priceTexts.loading : '');
        status.hidden = !pin.check || pin.check.text === '';
        check.addEventListener('click', event => {
            // Keep the tap inside the popup even when the cached response arrives immediately.
            event.stopPropagation();
            event.preventDefault();
            pin.check = {token: ++checkToken};
            check.disabled = true;
            status.hidden = false;
            status.textContent = priceTexts.loading;
            FuelHere.checkPrice(station.id, station.dailyReported, station.rawPrice ?? 0,
                !!station.self, pin.check.token, station.selection);
        });
        const history = priceAction(priceTexts.history, 'M3 4V20H21 M6 15L11 10L15 13L21 6');
        history.addEventListener('click', event => {
            event.stopPropagation();
            FuelHere.history(station.id, station.address);
        });
        status.setAttribute('aria-live', 'polite');
        const tools = element('div', 'price-actions');
        tools.append(check, history);
        box.append(tools, status);
    }
    if (station.open) {
        const hours = element('div', 'popup-hours');
        hours.append(element('div', 'popup-status ' + station.open, station.openText));
        if (station.hoursToday) hours.append(element('div', 'popup-small', station.hoursToday));
        if (station.services) {
            const tags = element('div', 'tags');
            for (const name of station.services) tags.append(element('span', 'tag', name));
            hours.append(tags);
        }
        if (station.phone) {
            const phone = element('a', 'popup-phone', station.phone);
            phone.href = 'tel:' + station.phone.replace(/[^0-9+]/g, '');
            hours.append(phone);
        }
        box.append(hours);
    }
    if (station.priceNote) box.append(element('div', 'popup-small', station.priceNote));
    if (station.roadNote) box.append(element('div', 'popup-small', station.roadNote));
    if (station.source) box.append(element('div', 'popup-small', station.source));
    const directions = element('button', 'button filled', station.directionsText);
    directions.addEventListener('click', () =>
        FuelHere.directions(station.lat, station.lng, station.brand + ' ' + (station.name || '')));
    const star = element('button', 'button outlined star', station.favorite ? '★' : '☆');
    star.title = station.favorite ? favoriteTexts.on : favoriteTexts.off;
    star.addEventListener('click', () => {
        station.favorite = FuelHere.toggleFavorite(station.id);
        star.textContent = station.favorite ? '★' : '☆';
        star.title = station.favorite ? favoriteTexts.on : favoriteTexts.off;
    });
    const actions = element('div', 'popup-actions');
    actions.append(directions);
    if (station.mimit) actions.append(star);
    box.append(actions);
    return box;
}
