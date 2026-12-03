/*
 * Copyright 2021, 2024 Uppsala University Library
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

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import se.uu.ub.cora.alvin.spies.spider.SpiderDependencyProviderSpy;
import se.uu.ub.cora.data.DataRecordGroup;
import se.uu.ub.cora.data.DataRecordLink;
import se.uu.ub.cora.data.spies.DataGroupSpy;
import se.uu.ub.cora.data.spies.DataRecordGroupSpy;
import se.uu.ub.cora.data.spies.DataRecordLinkSpy;
import se.uu.ub.cora.httphandler.spies.HttpHandlerFactorySpy;
import se.uu.ub.cora.httphandler.spies.HttpHandlerSpy;
import se.uu.ub.cora.logger.LoggerProvider;
import se.uu.ub.cora.logger.spies.LoggerFactorySpy;
import se.uu.ub.cora.spider.dependency.SpiderInstanceProvider;
import se.uu.ub.cora.spider.record.RecordNotFoundException;
import se.uu.ub.cora.spider.spies.SpiderInstanceFactorySpy;
import se.uu.ub.cora.spider.spies.UploaderSpy;
import se.uu.ub.cora.storage.spies.RecordStorageSpy;

public class MigrateBinaryRunnerTest {
	private static final String ALVIN_RECORD = "alvin-record";
	private static final String RECORD_ID_LINK1 = "7987";
	private static final String RECORD_ID_LINK2 = "6666";
	private static final String RECORD_ID_1 = "100";
	private static final String RECORD_ID_2 = "499";
	private static final String FINISHED = "finished";
	private static final String STARTED = "started";
	private static final int TOTAL_NUMBER_TO_PROCESS = 2;
	private static final int INDEX_BATCH_SIZE = 1000;
	private static final String BINARY_TEMPLATE_URL_ALVIN = ""
			+ "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:#RECORDID#/#BINARYID#";

	private static final String BINARY_TEMPLATE_URL_FEDORA = ""
			+ "http://localhost:8088/fedora/objects/alvin-record:#RECORDID#/datastreams/#BINARYID#/content";

	private SpiderDependencyProviderSpy dependencyProvider;
	// private Filter migrateBinaryFilter;
	private RecordStorageSpy recordStorage;
	private MigrateBinaryInfo migrateBinary;
	private MigrateBinaryRunner batchRunner;
	private MigrateBinaryStorerSpy storerSpy;
	// long lastLoopBeforeEnd;

	private int start = 0;
	private int totalNumberOfMatches = 2;
	// private int numberToReturnForReadList = 2;
	private List<DataRecordGroup> listOfDataRecordGroups = new ArrayList<>();
	// private RecordTypeHandlerSpy recordTypeHandlerSpy;
	private HttpHandlerFactorySpy httpHandlerFactory;
	private SpiderInstanceFactorySpy spiderInstanceFactorySpy;

	@BeforeMethod
	public void setUp() {
		setUpProviders();
		createDefaultParameters();
		setUpSpies();
		storerSpy = new MigrateBinaryStorerSpy();
		batchRunner = new MigrateBinaryRunner(dependencyProvider, storerSpy, httpHandlerFactory,
				migrateBinary);
		// lastLoopBeforeEnd = (migrateBinary.totalNumberToProcess / INDEX_BATCH_SIZE);
	}

	private void setUpProviders() {
		LoggerFactorySpy loggerFactory = new LoggerFactorySpy();
		LoggerProvider.setLoggerFactory(loggerFactory);

		spiderInstanceFactorySpy = new SpiderInstanceFactorySpy();
		SpiderInstanceProvider.setSpiderInstanceFactory(spiderInstanceFactorySpy);
	}

	private void createDefaultParameters() {
		String userId = "someUserId";
		// migrateBinaryFilter = new Filter();
		migrateBinary = new MigrateBinaryInfo("someRecordId", List.of(RECORD_ID_1, RECORD_ID_2),
				userId, BINARY_TEMPLATE_URL_ALVIN);
		migrateBinary.totalNumberToProcess = TOTAL_NUMBER_TO_PROCESS;
	}

	private void setUpSpies() {
		dependencyProvider = new SpiderDependencyProviderSpy();
		createRecordStorage();
		httpHandlerFactory = new HttpHandlerFactorySpy();
	}

	private void createRecordStorage() {
		recordStorage = new RecordStorageSpy();
		dependencyProvider.MRV.setDefaultReturnValuesSupplier("getRecordStorage",
				() -> recordStorage);

		DataRecordGroupSpy alvinRecord1 = createDataGroupWithFileSection(RECORD_ID_LINK1);
		DataRecordGroupSpy alvinRecord2 = createDataGroupWithFileSection(RECORD_ID_LINK2);
		recordStorage.MRV.setSpecificReturnValuesSupplier("read", () -> alvinRecord1, ALVIN_RECORD,
				RECORD_ID_1);
		recordStorage.MRV.setSpecificReturnValuesSupplier("read", () -> alvinRecord2, ALVIN_RECORD,
				RECORD_ID_2);
	}

	private DataRecordGroupSpy createDataGroupWithFileSection(String recordId) {
		DataRecordGroupSpy alvinRecord1 = new DataRecordGroupSpy();

		DataGroupSpy fileSection = createFileSection(recordId);
		alvinRecord1.MRV.setSpecificReturnValuesSupplier("getFirstGroupWithNameInData",
				() -> fileSection, "fileSection");

		return alvinRecord1;
	}

	private DataGroupSpy createFileSection(String recordId) {
		DataGroupSpy fileSection = new DataGroupSpy();
		DataGroupSpy fileGroup1 = createFileGroup(recordId, "FG1");
		DataGroupSpy fileGroup2 = createFileGroup(recordId, "FG2");
		fileSection.MRV.setSpecificReturnValuesSupplier("getAllGroupsWithNameInData",
				() -> List.of(fileGroup1, fileGroup2), "fileGroup");
		return fileSection;
	}

	private DataGroupSpy createFileGroup(String recordId, String fileGroupPrefix) {
		DataGroupSpy fileGroup = new DataGroupSpy();
		DataGroupSpy file = createFile(recordId, fileGroupPrefix, "FILE1");
		DataGroupSpy file2 = createFile(recordId, fileGroupPrefix, "FILE2");
		fileGroup.MRV.setSpecificReturnValuesSupplier("getAllGroupsWithNameInData",
				() -> List.of(file, file2), "file");
		return fileGroup;
	}

	private DataGroupSpy createFile(String recordId, String fileGroup, String fileName) {
		DataGroupSpy file = new DataGroupSpy();
		DataRecordLinkSpy fileLocation = createFileLocation(recordId, fileGroup, fileName);
		file.MRV.setSpecificReturnValuesSupplier("getFirstChildOfTypeAndName", () -> fileLocation,
				DataRecordLink.class, "fileLocation");

		return file;
	}

	private DataRecordLinkSpy createFileLocation(String recordId, String fileGroup,
			String fileName) {
		DataRecordLinkSpy fileLocation = new DataRecordLinkSpy();
		fileLocation.MRV.setDefaultReturnValuesSupplier("getLinkedRecordId",
				() -> "alvin-record_" + recordId + "-" + fileGroup + fileName);
		return fileLocation;
	}

	@Test
	public void testRecordsAreRead() {
		batchRunner.run();

		recordStorage.MCR.assertNumberOfCallsToMethod("read", 2);
		recordStorage.MCR.assertCalledParameters("read", ALVIN_RECORD, RECORD_ID_1);
		recordStorage.MCR.assertCalledParameters("read", ALVIN_RECORD, RECORD_ID_2);
	}

	@Test
	public void testRecordsNotFound() {
		Exception e = RecordNotFoundException.withMessage("record not found");
		recordStorage.MRV.setSpecificReturnValuesSupplier("read", () -> {
			sneakyThrow(e);
			return null;
		}, ALVIN_RECORD, RECORD_ID_2);

		batchRunner.run();

		recordStorage.MCR.assertNumberOfCallsToMethod("read", 2);
		recordStorage.MCR.assertCalledParameters("read", ALVIN_RECORD, RECORD_ID_1);
		recordStorage.MCR.assertCalledParameters("read", ALVIN_RECORD, RECORD_ID_2);

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinaryInfo", migrateBinary);
		Error error = migrateBinary.errors.get(0);
		assertEquals(error.recordId, RECORD_ID_2);
		assertEquals(error.message, e.getMessage());
	}

	public static <T extends Throwable> void sneakyThrow(Throwable t) throws T {
		throw (T) t;
	}

	@Test
	public void testMigrateInfoIsUpdated() {
		batchRunner.run();

		storerSpy.MCR.assertNumberOfCallsToMethod("store", 2);
		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.status", "started");
		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.numberOfProcessedRecords",
				1);
		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.numberOfMigratedBinaries",
				1);
		// TODO: test the rest
		// storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.amountOfMigratedData",
		// new BigDecimal(1));
		// storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.mbSec",
		// 1);

		// storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinaryInfo", migrateBinary);
		// recordStorage.MCR.assertNumberOfCallsToMethod("read", 2);
		// recordStorage.MCR.assertCalledParameters("read", ALVIN_RECORD, RECORD_ID_1);
		// recordStorage.MCR.assertCalledParameters("read", ALVIN_RECORD, RECORD_ID_2);
	}

	@Test
	public void testCreatedHttpHandlerWithCorrectUrlToGetBinary() {
		batchRunner.run();

		// String url1 = "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:"
		// + RECORD_ID_1 + "/FG1FILE1";
		// String url2 = "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:"
		// + RECORD_ID_2 + "/FG1FILE1";
		httpHandlerFactory.MCR.assertNumberOfCallsToMethod("factor", 8);
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "FG1FILE1");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "FG1FILE2");

		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "FG2FILE1");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "FG2FILE2");

		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "FG1FILE1");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "FG1FILE2");

		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "FG2FILE1");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "FG2FILE2");
	}

	private void assertCreatedHttpHandlerForRecordIdAndFileId(String recordId, String fileId) {
		String url = migrateBinary.binaryUrlTemplate.replaceAll("#RECORDID#", recordId);
		url = url.replaceAll("#BINARYID#", fileId);
		httpHandlerFactory.MCR.assertCalledParametersReturn("factor", url);
	}

	@Test
	public void testResponseBinaryFromHttpHandlerPassedOnToUploader() {
		batchRunner.run();

		spiderInstanceFactorySpy.MCR.assertNumberOfCallsToMethod("factorUploader", 8);

		HttpHandlerSpy httpHandler = (HttpHandlerSpy) httpHandlerFactory.MCR
				.getReturnValue("factor", 0);
		UploaderSpy uploaderSpy = (UploaderSpy) spiderInstanceFactorySpy.MCR
				.getReturnValue("factorUploader", 0);
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		// TODO: i am working here....
		uploaderSpy.MCR.assertParameters("internalUpload", 0, migrateBinary.userId, "binary",
				"fileName", httpHandler.MCR.getReturnValue("getResponseBinary", 0), "master");

	}

	@Test
	public void testOnlyForTest() {
		assertTrue(batchRunner instanceof Runnable);

		assertSame(batchRunner.onlyForTestGetDependencyProvider(), dependencyProvider);
		assertSame(batchRunner.onlyForTestGetMigrateBinaryStorer(), storerSpy);
		assertSame(batchRunner.onlyForTestGetHttpHandlerFactory(), httpHandlerFactory);
		assertSame(batchRunner.onlyForTestGetMigrateBinaryInfo(), migrateBinary);
	}

}