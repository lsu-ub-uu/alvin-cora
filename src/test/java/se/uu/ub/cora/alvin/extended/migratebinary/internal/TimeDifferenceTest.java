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

import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

public class TimeDifferenceTest {

	TimeDifference td = new TimeDifferenceImp();

	@Test
	public void testTimer() throws Exception {
		td.startTimer();
		Thread.sleep(10);
		long millis = td.getMillisSinceStart();

		assertTrue(millis >= 10L);
		assertTrue(millis < 20L);

		Thread.sleep(10);
		millis = td.getMillisSinceStart();

		assertTrue(millis >= 20L);
		assertTrue(millis < 40L);

	}

	@Test
	public void testResetTimer() throws Exception {
		td.startTimer();
		Thread.sleep(10);

		long millis = td.getMillisSinceStart();
		assertTrue(millis >= 10L);
		assertTrue(millis < 20L);

		td.startTimer();
		Thread.sleep(10);
		millis = td.getMillisSinceStart();

		assertTrue(millis >= 10L);
		assertTrue(millis < 20L);

	}
}
