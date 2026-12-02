/*
 * SPDX-License-Identifier: Apache-2.0
 */

package co.infinity.xparts.battery

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import co.infinity.xparts.R

class BypassChargingTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!BypassChargingUtils.isSupported()) {
            updateTile()
            return
        }
        val next = !BypassChargingUtils.isBypassRequested(this)
        val success = BypassChargingUtils.setBypassEnabled(this, next)
        if (success) {
            BypassChargingUtils.startService(this)
        } else {
            val msgRes = if (next && !BypassChargingUtils.isWiredConnected(this)) {
                R.string.bypass_charging_unplugged
            } else {
                R.string.bypass_charging_failed
            }
            Toast.makeText(this, msgRes, Toast.LENGTH_SHORT).show()
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        if (!BypassChargingUtils.isSupported()) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = getString(R.string.bypass_charging_title)
            tile.subtitle = getString(R.string.bypass_charging_tile_unavailable)
            tile.updateTile()
            return
        }
        val requested = BypassChargingUtils.isBypassRequested(this)
        val active = requested && BypassChargingUtils.isBypassActive()
        tile.state = if (requested) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.bypass_charging_title)
        tile.subtitle = getString(
            when {
                active -> R.string.bypass_charging_tile_on
                requested -> R.string.bypass_charging_tile_waiting
                else -> R.string.bypass_charging_tile_off
            }
        )
        tile.updateTile()
    }
}
