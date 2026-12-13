/*
 * This file is part of ESU - https://github.com/Rothes/ESU
 * Copyright (C) 2026 Rothes & contributors
 *
 * ESU is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * ESU is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with ESU. If not, see <https://www.gnu.org/licenses/>.
 */

package io.github.rothes.esu.bukkit.util.collection.fastutil.ints

import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue

class IntArrayQueue : IntArrayFIFOQueue() {

    fun indexOf(x: Int) : Int {
        var v = 0
        var i = start
        while (i != end) {
            if (array[i] == x) return v
            if (++i == length) i = 0
            v++
        }
        return -1
    }

    fun dropFirst(v: Int) {
        start += v
        if (start >= length) start -= length
    }

}