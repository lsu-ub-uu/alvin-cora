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
import se.uu.ub.cora.logger.LoggerProvider;
import se.uu.ub.cora.logger.spies.LoggerFactorySpy;
import se.uu.ub.cora.spider.record.RecordNotFoundException;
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
	private static final String BINARY_TEMPLATE_URL_ALVIN = "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:#RECORDID#/#BINARYID#";

	private static final String BINARY_TEMPLATE_URL_FEDORA = "http://localhost:8088/fedora/objects/alvin-record:#RECORDID#/datastreams/#BINARYID#/content";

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
		recordStorage.MRV.setReturnValues("read", List.of(alvinRecord1, alvinRecord2));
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
		fileSection.MRV.setSpecificReturnValuesSupplier("getAllGroupsWithNameInData",
				() -> List.of(fileGroup1), "fileGroup");
		return fileSection;
	}

	private DataGroupSpy createFileGroup(String recordId, String fileGroupPrefix) {
		DataGroupSpy fileGroup = new DataGroupSpy();
		DataGroupSpy file = createFile(recordId, fileGroupPrefix, "FILE1");
		fileGroup.MRV.setSpecificReturnValuesSupplier("getAllGroupsWithNameInData",
				() -> List.of(file), "file");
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

	// private StorageReadResult createSpiderReadResult() {
	// StorageReadResult readResult = new StorageReadResult();
	// readResult.start = start;
	// readResult.totalNumberOfMatches = totalNumberOfMatches;
	// if (numberToReturnForReadList > 0) {
	// listOfDataRecordGroups = new ArrayList<>();
	// addRecordsToList();
	// }
	// readResult.listOfDataRecordGroups = listOfDataRecordGroups;
	// return readResult;
	// }
	//
	// private void addRecordsToList() {
	// int i = start;
	// while (i < numberToReturnForReadList) {
	// DataRecordGroupSpy dataRecordGroup = new DataRecordGroupSpy();
	// String id = "someId" + i;
	// dataRecordGroup.MRV.setDefaultReturnValuesSupplier("getType", () -> "dummyRecordType");
	// dataRecordGroup.MRV.setDefaultReturnValuesSupplier("getId", () -> id);
	// listOfDataRecordGroups.add(dataRecordGroup);
	// i++;
	// }
	// }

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
	public void testCreatedHttpHandler() {
		batchRunner.run();

		// String url1 = "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:"
		// + RECORD_ID_1 + "/FG1FILE1";
		// String url2 = "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:"
		// + RECORD_ID_2 + "/FG1FILE1";

		String url = migrateBinary.binaryUrlTemplate.replaceAll("#RECORDID#", RECORD_ID_LINK1);
		url = url.replaceAll("#BINARYID#", "FG1FILE1");
		httpHandlerFactory.MCR.assertParameters("factor", 0, url);
		httpHandlerFactory.MCR.assertCalledParametersReturn("factor", url);
	}

	@Test
	public void testOnlyForTest() {
		assertTrue(batchRunner instanceof Runnable);

		assertSame(batchRunner.onlyForTestGetDependencyProvider(), dependencyProvider);
		assertSame(batchRunner.onlyForTestGetMigrateBinaryStorer(), storerSpy);
		assertSame(batchRunner.onlyForTestGetHttpHandlerFactory(), httpHandlerFactory);
		assertSame(batchRunner.onlyForTestGetMigrateBinaryInfo(), migrateBinary);
	}

	// @Test
	// public void testCorrectReadList() {
	// batchRunner.run();
	//
	// recordStorage.MCR.assertParameters("readList", 0, "someRecordType", migrateBinaryFilter);
	// recordStorage.MCR.assertNumberOfCallsToMethod("readList", 12);
	//
	// assertAllFiltersAreSentCorrectlyToReadList("readList");
	// }

	// class FilterRecorderRecordStorage extends RecordStorageSpy {
	// List<Long> from = new ArrayList<>();
	// List<Long> to = new ArrayList<>();
	//
	// public FilterRecorderRecordStorage() {
	// super();
	// MRV.setDefaultReturnValuesSupplier("readList", StorageReadResult::new);
	// }
	//
	// @Override
	// public StorageReadResult readList(String type, Filter filter) {
	// from.add(filter.fromNo);
	// to.add(filter.toNo);
	// return (StorageReadResult) MCR.addCallAndReturnFromMRV("type", type, "filter", filter);
	// };
	// }

	// private void assertAllFiltersAreSentCorrectlyToReadList(String methodName) {
	// long from = 1;
	// long toNo;
	// for (int batchLoopNumber = 0; batchLoopNumber < 12; batchLoopNumber++) {
	// toNo = from + INDEX_BATCH_SIZE - 1;
	// if (batchLoopNumber == lastLoopBeforeEnd) {
	// toNo = migrateBinary.totalNumberToProcess;
	// }
	// assertCorrectFilterForOneLoopInBatch(from, toNo, batchLoopNumber, methodName);
	// from = from + INDEX_BATCH_SIZE;
	// }
	// }

	// private void assertCorrectFilterForOneLoopInBatch(long from, long to, int batchLoopNumber,
	// String methodName) {
	// assertEquals(recordStorage.from.get(batchLoopNumber), from);
	// assertEquals(recordStorage.to.get(batchLoopNumber), to);
	// }

	@Test
	public void testCorrectCallForRecordTypeWhenRun() {
		// batchRunner.run();
		//
		// dependencyProvider.MCR.assertParameter("getRecordTypeHandler", 0, "recordTypeId",
		// migrateBinary.batchRecordId);
	}

	@Test
	public void testCorrectCallForTermCollectorWhenRun() {
		// batchRunner.run();
		//
		// String definitionId = (String) recordTypeHandlerSpy.MCR.getReturnValue("getDefinitionId",
		// 0);
		// StorageReadResult srr1 = (StorageReadResult) recordStorage.MCR.getReturnValue("readList",
		// 0);
		// List<DataRecordGroup> firstList = srr1.listOfDataRecordGroups;
		// termCollector.MCR.assertParameters("collectTerms", 0, definitionId, firstList.get(0));
		// termCollector.MCR.assertParameters("collectTerms", 1, definitionId, firstList.get(1));
		//
		// int numOfBatchesTimesTwoWhichIsReturned = 24;
		// termCollector.MCR.assertNumberOfCallsToMethod("collectTerms",
		// numOfBatchesTimesTwoWhichIsReturned);
	}

	@Test
	public void testCorrectCallToIndexPerBatch() {
		// batchRunner.run();
		//
		// termCollector.MCR.assertNumberOfCallsToMethod("collectTerms", 24);
		// recordIndexer.MCR.assertNumberOfCallsToMethod("indexDataWithoutExplicitCommit", 24);
		// int indexDataCall = 0;
		// for (int i = 0; i < 12; i++) {
		// assertCorrectParametersSentToIndex(recordTypeHandlerSpy, i, indexDataCall, 0);
		// indexDataCall++;
		// assertCorrectParametersSentToIndex(recordTypeHandlerSpy, i, indexDataCall, 1);
		// indexDataCall++;
		// }
	}

	// private void assertCorrectParametersSentToIndex(RecordTypeHandlerOldSpy recordTypeHandler,
	// int parameterIndex, int indexDataCall, int indexInReturnedList) {
	// StorageReadResult storageReadResult = (StorageReadResult) recordStorage.MCR
	// .getReturnValue("readList", parameterIndex);
	// CollectTerms collectTerms = (CollectTerms) termCollector.MCR.getReturnValue("collectTerms",
	// indexDataCall);
	// recordIndexer.MCR.assertParameters("indexDataWithoutExplicitCommit", indexDataCall,
	// "dummyRecordType", "someId" + indexInReturnedList, collectTerms.indexTerms,
	// storageReadResult.listOfDataRecordGroups.get(indexInReturnedList));
	// }

	@Test
	public void testCorrectCallToMigrateBinaryStorer() {
		// migrateBinary.numberOfProcessedRecords = 3;
		// batchRunner.run();
		//
		// storerSpy.MCR.assertNumberOfCallsToMethod("store", 13);
		//
		// long expectedNumberOfIndexedReturnedFromSpy = 2;
		// for (int i = 0; i < 12; i++) {
		// storerSpy.MCR.assertParameter("store", i, "migrateBinary.numberOfProcessedRecords",
		// expectedNumberOfIndexedReturnedFromSpy);
		// expectedNumberOfIndexedReturnedFromSpy += 2;
		// }
	}

	@Test
	public void testErrorIsStoredInMigrateBinary() {
		// recordIndexer.throwErrorOnEvenCalls = true;
		// batchRunner.run();
		//
		// for (int i = 0; i < 12; i++) {
		// List<Error> errors = (List<Error>) storerSpy.MCR
		// .getParameterForMethodAndCallNumberAndParameter("store", i,
		// "migrateBinary.errors");
		// assertEquals(errors.size(), 1);
		// assertEquals(errors.get(0).recordId, "someId1");
		// assertEquals(errors.get(0).message, "Some error from spy");
		//
		// }
		//
		// List<Error> errors = (List<Error>) storerSpy.MCR
		// .getParameterForMethodAndCallNumberAndParameter("store", 12,
		// "migrateBinary.errors");
		// assertEquals(errors.size(), 0);
	}

	@Test
	public void testUnexpectedError() {
		// recordStorage.MRV.setAlwaysThrowException("readList",
		// new RuntimeException("readList failed"));
		//
		// batchRunner.run();
		//
		// MigrateBinaryInfo migrateBinary = (MigrateBinaryInfo) storerSpy.MCR
		// .getParameterForMethodAndCallNumberAndParameter("store", 0, "migrateBinary");
		// List<Error> errors = migrateBinary.errors;
		// assertEquals(errors.size(), 1);
		// assertEquals(errors.get(0).recordId, "MigrateBinaryRunner");
		// assertEquals(errors.get(0).message, "readList failed");
		// assertEquals(migrateBinary.status, FINISHED);
	}

	@Test
	public void testStatusInMigrateBinary() {
		// numberToReturnForReadList = 2;
		//
		// batchRunner.run();
		//
		// storerSpy.MCR.assertNumberOfCallsToMethod("store", 13);
		// storerSpy.MCR.assertParameter("store", 0, "migrateBinary.status", STARTED);
		// storerSpy.MCR.assertParameter("store", 0, "migrateBinary.numberOfProcessedRecords", 2L);
		//
		// storerSpy.MCR.assertParameter("store", 10, "migrateBinary.status", STARTED);
		// storerSpy.MCR.assertParameter("store", 10, "migrateBinary.numberOfProcessedRecords",
		// 22L);
		//
		// storerSpy.MCR.assertParameter("store", 11, "migrateBinary.status", STARTED);
		// storerSpy.MCR.assertParameter("store", 11, "migrateBinary.numberOfProcessedRecords",
		// 24L);
		//
		// storerSpy.MCR.assertParameter("store", 12, "migrateBinary.status", FINISHED);
		// storerSpy.MCR.assertParameter("store", 12, "migrateBinary.numberOfProcessedRecords",
		// 24L);
	}

	@Test
	public void testCorrectToInFilterWhenSmallerThanDefaultTen() {
		// migrateBinary.totalNumberToProcess = 4;
		// batchRunner = new MigrateBinaryRunner(dependencyProvider, storerSpy, migrateBinary);
		//
		// batchRunner.run();
		//
		// Map<String, Object> parameters = recordStorage.MCR
		// .getParametersForMethodAndCallNumber("readList", 0);
		// Filter filter = (Filter) parameters.get("filter");
		// assertEquals(filter.toNo, 4);
	}
}