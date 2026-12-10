package git.artdeell.nemesis.input;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class LayoutSanitizer {

    // Maybe add more conditions here later?
    private static boolean isValidFormula(String formula) {
        // A layout may carry a button without a position formula (a hand-edited or converted
        // file). That button is not displayable, but it must not take the whole HUD down with it.
        if (formula == null) return false;
        return !formula.contains("Infinity") && !formula.contains("NaN");
    }

    private static boolean isSaneData(ControlData controlData) {
        if(controlData.getWidth() == 0 || controlData.getHeight() == 0) return false;
        return isValidFormula(controlData.dynamicX) && isValidFormula(controlData.dynamicY);
    }

    private static boolean checkEntry(Object entry) {
        if(entry instanceof ControlData) {
            return isSaneData((ControlData) entry);
        }else if(entry instanceof ControlDrawerData) {
            ControlDrawerData drawerData = (ControlDrawerData) entry;
            if(!isSaneData(drawerData.properties)) return false;
            sanitizeList(drawerData.buttonProperties);
            return true;
        }else return true; // Unknown entry: leave it alone instead of dropping the whole layout
    }

    private static boolean sanitizeList(List<?> controlDataList) {
        boolean madeChanges = false;
        Iterator<?> iterator = controlDataList.iterator();
        while(iterator.hasNext()) {
            if(!checkEntry(iterator.next())) {
                madeChanges = true;
                iterator.remove();
            }
        }
        return madeChanges;
    }

    /**
     * Check all buttons in a control layout and ensure they're sane (contain values valid enough
     * to be displayed properly). Removes any buttons deemed not sane.
     * @param controls the original control layout.
     * @return whether the sanitization process made any changes to the layout
     */
    public static boolean sanitizeLayout(CustomControls controls) {
        boolean madeChanges = sanitizeList(controls.mControlDataList);
        if(sanitizeList(controls.mDrawerDataList)) madeChanges = true;
        if(sanitizeList(controls.mJoystickDataList)) madeChanges = true;
        return madeChanges;
    }

    /**
     * Repairs layouts saved while {@code displayInGame}/{@code displayInMenu} were primitive
     * booleans: the editor of that era wrote its then-default {@code false} for every button the
     * player had not explicitly ticked, so loading such a layout today hides the whole HUD the
     * moment the game grabs the mouse — the touch controls are there in the menus and gone in
     * gameplay. A layout without a single in-game button is not a usable HUD, so every button is
     * shown in game again; a layout with at least one deliberate in-game button keeps its choices.
     *
     * @return whether the layout was changed
     */
    public static boolean repairLegacyVisibility(CustomControls controls) {
        List<ControlData> all = new ArrayList<>();
        if(controls.mControlDataList != null) all.addAll(controls.mControlDataList);
        if(controls.mDrawerDataList != null) {
            for(ControlDrawerData drawer : controls.mDrawerDataList) {
                if(drawer == null) continue;
                if(drawer.properties != null) all.add(drawer.properties);
                if(drawer.buttonProperties != null) all.addAll(drawer.buttonProperties);
            }
        }
        if(controls.mJoystickDataList != null) all.addAll(controls.mJoystickDataList);
        boolean anyButton = false;
        for(ControlData data : all) {
            if(data == null) continue;
            anyButton = true;
            if(data.isDisplayInGame()) return false; // A deliberate in-game button: keep the layout as authored
        }
        if(!anyButton) return false;
        for(ControlData data : all) {
            if(data != null) data.displayInGame = Boolean.TRUE;
        }
        return true;
    }
}
