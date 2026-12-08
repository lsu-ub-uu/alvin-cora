/*
 * Copyright 2021, 2024, 2026 Uppsala University Library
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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import se.uu.ub.cora.alvin.spies.spider.SpiderDependencyProviderSpy;
import se.uu.ub.cora.data.DataRecordLink;
import se.uu.ub.cora.data.spies.DataGroupSpy;
import se.uu.ub.cora.data.spies.DataRecordGroupSpy;
import se.uu.ub.cora.data.spies.DataRecordLinkSpy;
import se.uu.ub.cora.httphandler.spies.HttpHandlerFactorySpy;
import se.uu.ub.cora.httphandler.spies.HttpHandlerSpy;
import se.uu.ub.cora.logger.LoggerProvider;
import se.uu.ub.cora.logger.spies.LoggerFactorySpy;
import se.uu.ub.cora.spider.dependency.SpiderInstanceProvider;
import se.uu.ub.cora.spider.record.ConflictException;
import se.uu.ub.cora.spider.record.RecordNotFoundException;
import se.uu.ub.cora.spider.spies.SpiderInstanceFactorySpy;
import se.uu.ub.cora.spider.spies.UploaderSpy;
import se.uu.ub.cora.storage.spies.RecordStorageSpy;

public class MigrateBinaryRunnerTest {
	private static final String BINARY_FILE_SIZE = "9123456789";
	private static final String ALVIN_RECORD = "alvin-record";
	private static final String RECORD_ID_LINK1 = "7987";
	private static final String RECORD_ID_LINK2 = "6666";
	private static final String RECORD_ID_1 = "100";
	private static final String RECORD_ID_2 = "499";
	private static final String FINISHED = "finished";
	private static final String STARTED = "started";
	private static final int TOTAL_NUMBER_TO_PROCESS = 2;
	private static final BigDecimal BYTES_PER_MEBIBYTE = new BigDecimal("1048576");
	private static final String BINARY_TEMPLATE_URL_ALVIN = ""
			+ "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:#RECORDID#/#BINARYID#";

	private static final String BINARY_TEMPLATE_URL_FEDORA = ""
			+ "http://localhost:8088/fedora/objects/alvin-record:#RECORDID#/datastreams/#BINARYID#/content";

	private SpiderDependencyProviderSpy dependencyProvider;
	private RecordStorageSpy recordStorage;
	private MigrateBinaryInfo migrateInfo;
	private MigrateBinaryRunner batchRunner;
	private MigrateBinaryStorerSpy storerSpy;

	private HttpHandlerFactorySpy httpHandlerFactory;
	private SpiderInstanceFactorySpy spiderInstanceFactorySpy;
	private TimeDifferenceSpy timeDifference;

	@BeforeMethod
	public void setUp() {
		setUpProviders();
		createDefaultParameters();
		setUpSpies();
		storerSpy = new MigrateBinaryStorerSpy();
		setUpUploaderWithMultipleInstancesOfUploaders();
		timeDifference = new TimeDifferenceSpy();
		timeDifference.MRV.setReturnValues("getMillisSinceStart", List.of(123456L, 666666666L));
		batchRunner = new MigrateBinaryRunner(dependencyProvider, storerSpy, httpHandlerFactory,
				timeDifference, migrateInfo);

	}

	private void setUpUploaderWithMultipleInstancesOfUploaders() {
		spiderInstanceFactorySpy.MRV.setDefaultReturnValuesSupplier("factorUploader",
				this::createUploaderSpy);
	}

	private UploaderSpy createUploaderSpy() {
		UploaderSpy uSpy = new UploaderSpy();
		uSpy.MRV.setDefaultReturnValuesSupplier("internalUpload", this::createBinaryRecord);
		return uSpy;
	}

	private DataRecordGroupSpy createBinaryRecord() {
		DataRecordGroupSpy binaryRecordGroup = new DataRecordGroupSpy();
		DataGroupSpy masterGroup = new DataGroupSpy();
		binaryRecordGroup.MRV.setDefaultReturnValuesSupplier("getDataRecordGroup",
				() -> binaryRecordGroup);

		binaryRecordGroup.MRV.setSpecificReturnValuesSupplier("getFirstGroupWithNameInData",
				() -> masterGroup, "master");

		masterGroup.MRV.setSpecificReturnValuesSupplier("getFirstAtomicValueWithNameInData",
				() -> BINARY_FILE_SIZE, "fileSize");
		return binaryRecordGroup;
	}

	private void setUpProviders() {
		LoggerFactorySpy loggerFactory = new LoggerFactorySpy();
		LoggerProvider.setLoggerFactory(loggerFactory);

		spiderInstanceFactorySpy = new SpiderInstanceFactorySpy();
		SpiderInstanceProvider.setSpiderInstanceFactory(spiderInstanceFactorySpy);
	}

	private void createDefaultParameters() {
		String userId = "someUserId";
		migrateInfo = new MigrateBinaryInfo("someRecordId", List.of(RECORD_ID_1, RECORD_ID_2),
				userId, BINARY_TEMPLATE_URL_ALVIN);
		migrateInfo.totalNumberToProcess = TOTAL_NUMBER_TO_PROCESS;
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
		DataGroupSpy fileGroup1 = createFileGroup(recordId, "ATTACHMENT1-");
		DataGroupSpy fileGroup2 = createFileGroup(recordId, "ATTACHMENT2-");
		fileSection.MRV.setSpecificReturnValuesSupplier("getAllGroupsWithNameInData",
				() -> List.of(fileGroup1, fileGroup2), "fileGroup");
		return fileSection;
	}

	private DataGroupSpy createFileGroup(String recordId, String fileGroupPrefix) {
		DataGroupSpy fileGroup = new DataGroupSpy();
		DataGroupSpy file = createFile(recordId, fileGroupPrefix + "0001");
		DataGroupSpy file2 = createFile(recordId, fileGroupPrefix + "0002");
		fileGroup.MRV.setSpecificReturnValuesSupplier("getAllGroupsWithNameInData",
				() -> List.of(file, file2), "file");
		return fileGroup;
	}

	private DataGroupSpy createFile(String recordId, String fileName) {
		DataGroupSpy file = new DataGroupSpy();
		DataRecordLinkSpy fileLocation = createFileLocation(recordId, fileName);
		file.MRV.setSpecificReturnValuesSupplier("getFirstChildOfTypeAndName", () -> fileLocation,
				DataRecordLink.class, "fileLocation");

		return file;
	}

	private DataRecordLinkSpy createFileLocation(String recordId, String fileName) {
		DataRecordLinkSpy fileLocation = new DataRecordLinkSpy();
		fileLocation.MRV.setDefaultReturnValuesSupplier("getLinkedRecordId",
				() -> createBinaryId(recordId, fileName));
		return fileLocation;
	}

	private String createBinaryId(String recordId, String fileName) {
		// <linkedRecordId>alvin-record_21258-ATTACHMENT-0001</linkedRecordId>
		return "alvin-record_" + recordId + "-" + fileName;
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

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinaryInfo", migrateInfo);
		Error error = migrateInfo.errors.get(0);
		assertEquals(error.recordId, RECORD_ID_2);
		assertEquals(error.message, e.getMessage());
	}

	public static <T extends Throwable> void sneakyThrow(Throwable t) throws T {
		throw (T) t;
	}

	@Test
	public void testMigrateInfoIsUpdated() {
		batchRunner.run();

		timeDifference.MCR.assertMethodWasCalled("startTimer");

		storerSpy.MCR.assertNumberOfCallsToMethod("store", 3);

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.status", STARTED);
		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.numberOfProcessedRecords",
				1);
		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.numberOfMigratedBinaries",
				4);
		long fileSize = Long.parseLong(BINARY_FILE_SIZE);
		BigDecimal amountMiBFirstUpdate = convertBytesToMiB(4 * fileSize);
		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.amountOfMigratedData",
				amountMiBFirstUpdate);

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.elapsedTime",
				"00h 02m 03s");

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.mbSec",
				getExpectedMiBSec(0, amountMiBFirstUpdate));

		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.status", "started");
		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.numberOfProcessedRecords",
				2);
		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.numberOfMigratedBinaries",
				8);
		BigDecimal amountMiBSecondUpdate = convertBytesToMiB(8 * fileSize);
		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.amountOfMigratedData",
				amountMiBSecondUpdate);
		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.amountOfMigratedData",
				BigDecimal.valueOf(69606.45));
		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.elapsedTime",
				"185h 11m 06s");
		storerSpy.MCR.assertParameterAsEqual("store", 1, "migrateBinary.mbSec",
				getExpectedMiBSec(1, amountMiBSecondUpdate));

		storerSpy.MCR.assertParameterAsEqual("store", 2, "migrateBinary.elapsedTime",
				"185h 11m 06s");
		storerSpy.MCR.assertParameterAsEqual("store", 2, "migrateBinary.status", FINISHED);
	}

	private BigDecimal getExpectedMiBSec(int timerCallNo, BigDecimal amountMiBFirstUpdate) {
		long partialTime = (long) timeDifference.MCR.getReturnValue("getMillisSinceStart",
				timerCallNo);
		double seconds = partialTime / 1000D;
		return amountMiBFirstUpdate.divide(BigDecimal.valueOf(seconds), 2, RoundingMode.HALF_UP);
	}

	private BigDecimal convertBytesToMiB(long fourTime) {
		BigDecimal binaryAmountB = new BigDecimal(fourTime);
		return binaryAmountB.divide(BYTES_PER_MEBIBYTE, 2, RoundingMode.HALF_UP);
	}

	@Test
	public void testCreatedHttpHandlerWithCorrectUrlToGetBinary() {
		batchRunner.run();

		httpHandlerFactory.MCR.assertNumberOfCallsToMethod("factor", 8);
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "ATTACHMENT1-0001");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "ATTACHMENT1-0002");

		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "ATTACHMENT2-0001");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK1, "ATTACHMENT2-0002");

		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "ATTACHMENT1-0001");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "ATTACHMENT1-0002");

		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "ATTACHMENT2-0001");
		assertCreatedHttpHandlerForRecordIdAndFileId(RECORD_ID_LINK2, "ATTACHMENT2-0002");
	}

	private void assertCreatedHttpHandlerForRecordIdAndFileId(String recordId, String fileId) {
		String url = getClassicUrl(recordId, fileId);
		httpHandlerFactory.MCR.assertCalledParametersReturn("factor", url);
	}

	private String getClassicUrl(String recordId, String fileId) {
		String url = migrateInfo.binaryUrlTemplate.replaceAll("#RECORDID#", recordId);
		return url.replaceAll("#BINARYID#", fileId);
	}

	@Test
	public void testResponseBinaryFromHttpHandlerPassedOnToUploader() {
		batchRunner.run();

		httpHandlerFactory.MCR.assertNumberOfCallsToMethod("factor", 8);
		spiderInstanceFactorySpy.MCR.assertNumberOfCallsToMethod("factorUploader", 8);

		assertCallToUpload(0, RECORD_ID_LINK1, "ATTACHMENT1-0001");
		assertCallToUpload(1, RECORD_ID_LINK1, "ATTACHMENT1-0002");
		assertCallToUpload(2, RECORD_ID_LINK1, "ATTACHMENT2-0001");
		assertCallToUpload(3, RECORD_ID_LINK1, "ATTACHMENT2-0002");
		assertCallToUpload(4, RECORD_ID_LINK2, "ATTACHMENT1-0001");
		assertCallToUpload(5, RECORD_ID_LINK2, "ATTACHMENT1-0002");
		assertCallToUpload(6, RECORD_ID_LINK2, "ATTACHMENT2-0001");
		assertCallToUpload(7, RECORD_ID_LINK2, "ATTACHMENT2-0002");
	}

	private void assertCallToUpload(int uploadCallNo, String recordIdLink, String fileName) {
		String classicUrl = getClassicUrl(recordIdLink, fileName);

		HttpHandlerSpy httpHandler = (HttpHandlerSpy) httpHandlerFactory.MCR
				.assertCalledParametersReturn("factor", classicUrl);
		UploaderSpy uploaderSpy = (UploaderSpy) spiderInstanceFactorySpy.MCR
				.getReturnValue("factorUploader", uploadCallNo);

		uploaderSpy.MCR.assertParameters("internalUpload", 0, migrateInfo.userId, "binary",
				createBinaryId(recordIdLink, fileName),
				httpHandler.MCR.getReturnValue("getResponseBinary", 0), "master");
	}

	@Test
	public void testErrorFactoringURLCanLeadToZeroTimeDifference() {
		RuntimeException e = new RuntimeException("url is wrong");
		httpHandlerFactory.MRV.setAlwaysThrowException("factor", e);
		timeDifference.MRV.setReturnValues("getMillisSinceStart", List.of(0L));

		batchRunner.run();

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinary.mbSec",
				new BigDecimal("0"));
	}

	@Test
	public void testErrorReadingBinary() {
		HttpHandlerSpy httpHandlerSpy = new HttpHandlerSpy();
		httpHandlerSpy.MRV.setDefaultReturnValuesSupplier("getResponseCode", () -> 404);
		httpHandlerSpy.MRV.setDefaultReturnValuesSupplier("getResponseText",
				() -> "Attachment not found");
		httpHandlerFactory.MRV.setDefaultReturnValuesSupplier("factor", () -> httpHandlerSpy);

		batchRunner.run();

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinaryInfo", migrateInfo);
		assertEquals(migrateInfo.errors.size(), 2);
		Error error = migrateInfo.errors.get(0);

		assertEquals(error.recordId, RECORD_ID_1);
		assertEquals(error.message,
				"Error downloading binary, from url: "
						+ getClassicUrl(RECORD_ID_LINK1, "ATTACHMENT1-0001")
						+ ", responseCode: 404 and responseText: Attachment not found");
	}

	@Test
	public void testBinaryAlreadyUploadedCreateErrorAndCarryOn() {
		setUpUploaderThrowsConflictException();

		batchRunner.run();

		storerSpy.MCR.assertParameterAsEqual("store", 0, "migrateBinaryInfo", migrateInfo);
		assertEquals(migrateInfo.errors.size(), 8);
		Error error0 = migrateInfo.errors.get(0);
		assertEquals(error0.recordId, RECORD_ID_1);
		assertEquals(error0.message, "WARNING! Binary not uploaded as: " + "some error uploading");
		Error error7 = migrateInfo.errors.get(0);
		assertEquals(error7.recordId, RECORD_ID_1);
		assertEquals(error7.message, "WARNING! Binary not uploaded as: " + "some error uploading");
	}

	private void setUpUploaderThrowsConflictException() {
		spiderInstanceFactorySpy.MRV.setDefaultReturnValuesSupplier("factorUploader",
				this::createUploaderSpyThrowsConflictException);
	}

	private UploaderSpy createUploaderSpyThrowsConflictException() {
		UploaderSpy uSpy = new UploaderSpy();
		uSpy.MRV.setAlwaysThrowException("internalUpload",
				ConflictException.withMessage("some error uploading"));
		return uSpy;
	}

	@Test
	public void testOnlyForTest() {
		assertTrue(batchRunner instanceof Runnable);

		assertSame(batchRunner.onlyForTestGetDependencyProvider(), dependencyProvider);
		assertSame(batchRunner.onlyForTestGetMigrateBinaryStorer(), storerSpy);
		assertSame(batchRunner.onlyForTestGetHttpHandlerFactory(), httpHandlerFactory);
		assertSame(batchRunner.onlyForTestGetTimeDifference(), timeDifference);
		assertSame(batchRunner.onlyForTestGetMigrateBinaryInfo(), migrateInfo);
	}

}