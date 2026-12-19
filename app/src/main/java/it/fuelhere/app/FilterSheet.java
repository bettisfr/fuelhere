package it.fuelhere.app;

import android.app.Activity;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import it.fuelhere.app.data.FuelMode;
import it.fuelhere.app.data.FuelType;
import it.fuelhere.app.map.Brands;
import it.fuelhere.app.map.MapFilter;
import it.fuelhere.app.ui.FlowLayout;
import it.fuelhere.app.ui.FuelLabels;
import it.fuelhere.app.ui.Sheet;

final class FilterSheet {
    record Selection(FuelType fuel, FuelMode mode, MapFilter filter) {}
    private final Activity activity;
    private final FuelType fuel;
    private final FuelMode mode;
    private final MapFilter filter;
    private final Consumer<Selection> apply;

    FilterSheet(Activity activity, FuelType fuel, FuelMode mode, MapFilter filter,
                       Consumer<Selection> apply) {
        this.activity = activity;
        this.fuel = fuel;
        this.mode = mode;
        this.filter = filter;
        this.apply = apply;
    }

    void show(List<String> listedBrands) {
        Sheet sheet = new Sheet(activity, activity.getString(R.string.filters_title));
        FuelType[] chosenFuel = {fuel};
        FuelMode[] chosenMode = {mode};
        MapFilter.Roads[] chosenRoads = {filter.roads()};
        boolean[] switches = {filter.belowAverage(), filter.recentOnly(), filter.hideClosed()};
        Set<String> chosenBrands = new LinkedHashSet<>(filter.brands());
        chosenBrands.retainAll(brandKeys(listedBrands));

        sheet.section(R.string.fuel_choice_title);
        single(sheet, new FuelType[]{FuelType.GASOLINE, FuelType.DIESEL, FuelType.LPG, FuelType.CNG,
                FuelType.HVO, FuelType.PREMIUM_GASOLINE, FuelType.PREMIUM_DIESEL, FuelType.LNG}, chosenFuel, each -> activity.getString(FuelLabels.fuelName(each)));
        sheet.section(R.string.mode_choice_title);
        single(sheet, FuelMode.values(), chosenMode, each -> activity.getString(FuelLabels.modeName(each)));
        sheet.section(R.string.roads_title);
        int[] roadNames = {R.string.roads_all, R.string.roads_no_highways, R.string.roads_highways_only};
        single(sheet, MapFilter.Roads.values(), chosenRoads, each -> activity.getString(roadNames[each.ordinal()]));

        sheet.section(R.string.price_title);
        FlowLayout prices = sheet.chips();
        toggle(sheet, prices, R.string.filter_below_average, switches, 0);
        toggle(sheet, prices, R.string.filter_recent, switches, 1);
        sheet.section(R.string.hours_title);
        toggle(sheet, sheet.chips(), R.string.filter_hide_closed, switches, 2);

        sheet.section(R.string.brands_title);
        FlowLayout brands = sheet.chips();
        TextView all = sheet.chip(brands, activity.getString(R.string.brands_all), chosenBrands.isEmpty(), null);
        List<TextView> brandChips = new ArrayList<>();
        for (String key : brandKeys(listedBrands)) {
            TextView chip = sheet.chip(brands, brandLabel(key), chosenBrands.contains(key), view -> {
                if (!chosenBrands.remove(key)) chosenBrands.add(key);
                view.setSelected(chosenBrands.contains(key));
                all.setSelected(chosenBrands.isEmpty());
            });
            brandChips.add(chip);
        }

        all.setOnClickListener(view -> {
            chosenBrands.clear();
            for (TextView chip : brandChips) chip.setSelected(false);
            all.setSelected(true);
        });

        sheet.button(activity.getString(R.string.filters_reset), false, 1, () -> {
            sheet.dismiss();
            apply.accept(new Selection(fuel, FuelMode.LOWEST, MapFilter.NONE));
        });
        sheet.button(activity.getString(R.string.filters_apply), true, 1, () -> {
            sheet.dismiss();
            apply.accept(new Selection(chosenFuel[0], chosenMode[0],
                    new MapFilter(chosenRoads[0], switches[0], switches[1], chosenBrands, switches[2])));
        });
        sheet.show();
    }

    /** Chips of which exactly one is chosen, kept in {@code chosen[0]}. */
    private <T> void single(Sheet sheet, T[] values, T[] chosen, Function<T, String> label) {
        FlowLayout row = sheet.chips();
        List<TextView> chips = new ArrayList<>();
        for (T value : values) {
            chips.add(sheet.chip(row, label.apply(value), value == chosen[0], view -> {
                chosen[0] = value;
                for (TextView chip : chips) chip.setSelected(chip == view);
            }));
        }

    }

    /** A chip that switches {@code switches[index]} on and off. */
    private void toggle(Sheet sheet, FlowLayout row, int label, boolean[] switches, int index) {
        sheet.chip(row, activity.getString(label), switches[index], view -> {
            switches[index] = !switches[index];
            view.setSelected(switches[index]);
        });
    }

    /** The keys the brand choice offers: the listed brands and the rest together. */
    private static Set<String> brandKeys(List<String> listedBrands) {
        Set<String> keys = new LinkedHashSet<>(listedBrands);
        keys.add(MapFilter.OTHER_BRANDS);
        return keys;
    }

    private String brandLabel(String key) {
        if (key.equals(MapFilter.OTHER_BRANDS)) return activity.getString(R.string.brands_other);
        String name = Brands.name(key);
        return name != null ? name : activity.getString(R.string.brands_unbranded);
    }

}
