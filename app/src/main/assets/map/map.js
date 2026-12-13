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
let averageBox;

function initialize(options) {
    document.documentElement.classList.toggle('dark', options.dark);
    document.documentElement.lang = options.language;
    map = L.map('map', {zoomControl: false, minZoom: 5, maxZoom: 19, zoomSnap: 0.5})
        .setView(options.center, options.zoom);
    map.attributionControl.setPrefix(false);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        maxZoom: 19, className: 'basemap',
        attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> · ' + options.dataCredit,
        referrerPolicy: 'strict-origin-when-cross-origin',
    }).addTo(map);
    groups = L.layerGroup().addTo(map);
    stations = L.layerGroup().addTo(map);
    if (options.location) setLocation(options.location[0], options.location[1], false);
    map.on('moveend', report);
    report();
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

// The average believable price in view, in a badge at the top right.
function showAverage(text) {
    if (!averageBox) {
        averageBox = element('div', 'average');
        document.getElementById('map').appendChild(averageBox);
    }
    averageBox.textContent = text || '';
    averageBox.style.display = text ? 'block' : 'none';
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
    hideClosed = data.hideClosed;
    favoriteTexts = {on: data.favoriteOn, off: data.favoriteOff};
    showAverage(data.averageText);
    groups.clearLayers();
    for (const group of data.clusters) {
        const size = group.count >= 1000 ? 50 : group.count >= 100 ? 46 : 40;
        const html = element('div');
        html.append(element('b', null, group.countText));
        if (group.price) html.append(element('span', null, group.price));
        const icon = L.divIcon({className: 'cluster' + (group.band >= 0 ? ' band' + group.band : ''),
            html, iconSize: [size, size]});
        L.marker([group.lat, group.lng], {icon, keyboard: false}).addTo(groups)
            .on('click', () => map.setView([group.lat, group.lng], Math.min(map.getZoom() + 2, 17)));
    }
    const next = new Map();
    for (const station of data.stations) {
        const known = pins.get(station.id);
        if (known) {
            // Hours fetched since the last drawing are kept until the stored ones come with the data.
            if (!station.open && known.station.open) copyHours(known.station, station);
            const changed = JSON.stringify(known.station) !== JSON.stringify(station);
            known.station = station;
            if (changed) {
                known.marker.setIcon(pinIcon(station));
                if (known.marker.isPopupOpen()) known.marker.setPopupContent(popup(station));
            }
            next.set(station.id, known);
        } else {
            const pin = {station};
            pin.marker = L.marker([station.lat, station.lng], {icon: pinIcon(station), title: station.name})
                .addTo(stations).bindPopup(() => popup(pin.station), {maxWidth: 260, offset: [0, -42]});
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

const HOURS_KEYS = ['open', 'openText', 'hoursToday', 'services', 'phone'];
let lastShown = new Set();

function copyHours(from, to) {
    for (const key of HOURS_KEYS) if (from[key] != null) to[key] = from[key];
}

// Price above, brand below, and a tip at the station: the marker is anchored at the tip.
function pinIcon(station) {
    const priced = station.price != null;
    const pin = element('div', 'pin' + (station.highway ? ' highway' : ''));
    const box = element('div', 'box');
    const valueClass = !priced ? 'empty' : station.band >= 0 ? 'band' + station.band : 'suspect';
    box.append(element('div', 'value ' + valueClass, priced ? station.price : '–'));
    const brand = element('div', 'brand');
    // Open, closed or undeclared now; hollow until the station's hours are fetched.
    brand.append(element('i', 'led ' + (station.open || 'none')), element('span', null, station.brand));
    box.append(brand);
    pin.append(box, element('div', 'tip'));
    return L.divIcon({className: 'pin-anchor', html: pin, iconSize: [0, 0], iconAnchor: [0, 0]});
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

function popup(station) {
    const box = element('div');
    box.append(element('div', 'popup-title', station.brand));
    if (station.name) box.append(element('div', null, station.name));
    box.append(element('div', 'popup-muted', station.address));
    if (station.price != null) {
        box.append(element('div', 'popup-price', station.priceLine));
        box.append(element('div', 'popup-muted', station.reported));
    } else {
        box.append(element('div', 'popup-muted', station.noPrice));
    }
    if (station.open) {
        const hours = element('div', 'popup-hours');
        hours.append(element('div', 'popup-status ' + station.open, station.openText));
        if (station.hoursToday) hours.append(element('div', null, station.hoursToday));
        if (station.services) hours.append(element('div', 'popup-muted', station.services));
        if (station.phone) hours.append(element('div', 'popup-muted', station.phone));
        box.append(hours);
    }
    const directions = element('a', 'popup-directions', station.directionsText);
    directions.href = '#';
    directions.addEventListener('click', event => {
        event.preventDefault();
        FuelHere.directions(station.lat, station.lng, station.brand + ' ' + (station.name || ''));
    });
    const star = element('a', 'popup-favorite', (station.favorite ? '★ ' : '☆ ')
        + (station.favorite ? favoriteTexts.on : favoriteTexts.off));
    star.href = '#';
    star.addEventListener('click', event => {
        event.preventDefault();
        station.favorite = FuelHere.toggleFavorite(station.id);
        star.textContent = (station.favorite ? '★ ' : '☆ ') + (station.favorite ? favoriteTexts.on : favoriteTexts.off);
    });
    const actions = element('div', 'popup-actions');
    actions.append(directions, star);
    box.append(actions);
    return box;
}
