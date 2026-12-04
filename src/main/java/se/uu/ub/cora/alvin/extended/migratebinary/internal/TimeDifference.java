/*
 * Copyright 2026 Uppsala University Library
 *
 * This file is part of Cora.
 *
 *     Cora is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Cora is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with Cora.  If not, see <http://www.gnu.org/licenses/>.
 */
package se.uu.ub.cora.alvin.extended.migratebinary.internal;

/**
 * Measures elapsed time from a started timer.
 */
public interface TimeDifference {

	/**
	 * startTimer starts or resets the timer.
	 */
	void startTimer();

	/**
	 * getMillisSinceStart returns the number of milliseconds elapsed since the timer was started.
	 *
	 * @return elapsed time in milliseconds
	 */
	long getMillisSinceStart();
}
