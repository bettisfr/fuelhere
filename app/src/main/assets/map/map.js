'use strict';

// The station map. Java (StationMap) owns the data: the page reports what the user sees through the
// FuelHere bridge and draws the stations or groups of stations it gets back.
let map;
let stations;
let here;
// The markers drawn one by one, by station id, so their opening hours can be filled in as they arrive.
let pins = new Map();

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

function element(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text != null) node.textContent = text;
    return node;
}

function showStations(data) {
    stations.clearLayers();
    pins = new Map();
    for (const group of data.clusters) {
        const size = group.count >= 1000 ? 50 : group.count >= 100 ? 46 : 40;
        const html = element('div');
        html.append(element('b', null, group.countText));
        if (group.price) html.append(element('span', null, group.price));
        const icon = L.divIcon({className: 'cluster' + (group.band >= 0 ? ' band' + group.band : ''),
            html, iconSize: [size, size]});
        L.marker([group.lat, group.lng], {icon, keyboard: false}).addTo(stations)
            .on('click', () => map.setView([group.lat, group.lng], Math.min(map.getZoom() + 2, 17)));
    }
    for (const station of data.stations) {
        const marker = L.marker([station.lat, station.lng], {icon: pinIcon(station), title: station.name})
            .addTo(stations).bindPopup(() => popup(station), {maxWidth: 260, offset: [0, -42]});
        pins.set(station.id, {station, marker});
    }
}

// Price above, brand below, and a tip at the station: the marker is anchored at the tip.
function pinIcon(station) {
    const priced = station.price != null;
    const pin = element('div', 'pin' + (station.motorway ? ' motorway' : ''));
    const box = element('div', 'box');
    const valueClass = !priced ? 'empty' : station.band >= 0 ? 'band' + station.band : 'suspect';
    box.append(element('div', 'value ' + valueClass, priced ? station.price : '–'));
    const brand = element('div', 'brand');
    const dot = element('i', 'dot');
    dot.style.background = station.brandColor;
    brand.append(dot, element('span', null, station.brand));
    box.append(brand);
    pin.append(box, element('div', 'tip'));
    if (station.open) pin.append(element('i', 'led ' + station.open));
    return L.divIcon({className: 'pin-anchor', html: pin, iconSize: [0, 0], iconAnchor: [0, 0]});
}

// A station's opening hours arrived from the portal: light its marker and refresh an open popup.
function updateHours(info) {
    const pin = pins.get(info.id);
    if (!pin) return;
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
    return box;
}
