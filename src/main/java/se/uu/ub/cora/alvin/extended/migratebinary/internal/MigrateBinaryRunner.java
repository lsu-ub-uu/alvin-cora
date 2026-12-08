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

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import se.uu.ub.cora.alvin.batch.BatchRunner;
import se.uu.ub.cora.data.DataGroup;
import se.uu.ub.cora.data.DataRecordGroup;
import se.uu.ub.cora.data.DataRecordLink;
import se.uu.ub.cora.httphandler.HttpHandler;
import se.uu.ub.cora.httphandler.HttpHandlerFactory;
import se.uu.ub.cora.spider.binary.Uploader;
import se.uu.ub.cora.spider.dependency.SpiderDependencyProvider;
import se.uu.ub.cora.spider.dependency.SpiderInstanceProvider;
import se.uu.ub.cora.spider.record.ConflictException;
import se.uu.ub.cora.storage.RecordStorage;

public class MigrateBinaryRunner implements BatchRunner, Runnable {

	private static final BigDecimal BYTES_PER_MEBIBYTE = new BigDecimal("1048576");
	private SpiderDependencyProvider dependencyProvider;
	private MigrateBinaryInfo migrateInfo;
	private RecordStorage recordStorage;
	private MigrateBinaryStorer storer;
	private HttpHandlerFactory httpHandlerFactory;
	private long amountSizeForJob = 0;
	private TimeDifference timeDifference;
	private long millisSinceStart;

	public MigrateBinaryRunner(SpiderDependencyProvider dependencyProvider,
			MigrateBinaryStorer storer, HttpHandlerFactory httpHandlerFactory,
			TimeDifference timeDifference, MigrateBinaryInfo migrateInfo) {
		this.dependencyProvider = dependencyProvider;
		this.storer = storer;
		this.httpHandlerFactory = httpHandlerFactory;
		this.timeDifference = timeDifference;
		this.migrateInfo = migrateInfo;
	}

	@Override
	public void run() {
		timeDifference.startTimer();
		recordStorage = dependencyProvider.getRecordStorage();

		for (String recordId : migrateInfo.recordIds) {
			migrateBinariesFromRecordId(recordId);
		}
		migrateInfo.status = "finished";
		storeMigrateBinary();
	}

	private void migrateBinariesFromRecordId(String recordId) {
		try {
			tryToMigrateBinariesFromRecordId(recordId);
		} catch (Exception e) {
			Error error = new Error(recordId, e.getMessage());
			migrateInfo.errors.add(error);
		}
		migrateInfo.amountOfMigratedData = convertBytestoMiB(amountSizeForJob);
		millisSinceStart = timeDifference.getMillisSinceStart();
		migrateInfo.elapsedTime = calculateElapsedTime();
		migrateInfo.mbSec = toMiBpSec(migrateInfo.amountOfMigratedData);
		migrateInfo.numberOfProcessedRecords++;
		storeMigrateBinary();
	}

	private void tryToMigrateBinariesFromRecordId(String recordId) {
		List<DataGroup> fileGroups = getFileGroupsForRecordIdFromStorage(recordId);
		for (DataGroup fileGroup : fileGroups) {
			migrateBinariesForFileGroup(recordId, fileGroup);
		}
	}

	private List<DataGroup> getFileGroupsForRecordIdFromStorage(String recordId) {
		DataRecordGroup dataRecordGroup = recordStorage.read("alvin-record", recordId);
		DataGroup fileSection = dataRecordGroup.getFirstGroupWithNameInData("fileSection");
		return fileSection.getAllGroupsWithNameInData("fileGroup");
	}

	private void migrateBinariesForFileGroup(String recordId, DataGroup fileGroup) {
		List<DataGroup> files = fileGroup.getAllGroupsWithNameInData("file");
		for (DataGroup file : files) {
			amountSizeForJob += migrateBinaryForFile(recordId, file);
		}
	}

	private long migrateBinaryForFile(String recordId, DataGroup file) {
		try {
			return tryToMigrateBinaryForFile(file);
		} catch (ConflictException e) {
			Error error = new Error(recordId, "WARNING! Binary not uploaded as: " + e.getMessage());
			migrateInfo.errors.add(error);
		}
		return 0L;
	}

	private long tryToMigrateBinaryForFile(DataGroup file) {
		String binaryId = getBinaryId(file);
		InputStream responseBinary = getInputstreamForBinaryFromInfoInFileGroup(binaryId);

		DataRecordGroup binaryRG = uploadBinary(binaryId, responseBinary);

		migrateInfo.numberOfMigratedBinaries++;
		DataGroup masterG = binaryRG.getFirstGroupWithNameInData("master");
		String fileSizeBinary = masterG.getFirstAtomicValueWithNameInData("fileSize");
		return Long.parseLong(fileSizeBinary);
	}

	private String getBinaryId(DataGroup file) {
		DataRecordLink fileLocation = file.getFirstChildOfTypeAndName(DataRecordLink.class,
				"fileLocation");
		return fileLocation.getLinkedRecordId();
	}

	private InputStream getInputstreamForBinaryFromInfoInFileGroup(String binaryId) {
		String url = constructBinaryUrlFromUrlTemplateAndFile(binaryId);
		HttpHandler httpHandler = httpHandlerFactory.factor(url);
		int responseCode = httpHandler.getResponseCode();
		if (responseCode != 200) {
			throw new RuntimeException(
					"Error downloading binary, from url: " + url + ", responseCode: " + responseCode
							+ " and " + "responseText: " + httpHandler.getResponseText());
		}
		return httpHandler.getResponseBinary();
	}

	private String constructBinaryUrlFromUrlTemplateAndFile(String binaryId) {
		Pattern pattern = Pattern.compile("^alvin-record_(\\d+)-(.+)$");
		Matcher matcher = pattern.matcher(binaryId);
		matcher.matches();
		String extractedId = matcher.group(1);
		String fileName = matcher.group(2);

		return migrateInfo.binaryUrlTemplate.replace("#RECORDID#", extractedId)
				.replace("#BINARYID#", fileName);
	}

	private DataRecordGroup uploadBinary(String binaryId, InputStream responseBinary) {
		Uploader uploader = SpiderInstanceProvider.getUploader();
		return uploader.internalUpload(migrateInfo.userId, "binary", binaryId, responseBinary,
				"master");
	}

	private BigDecimal convertBytestoMiB(long amountSizeForRecord) {
		BigDecimal binaryAmountB = BigDecimal.valueOf(amountSizeForRecord);
		return binaryAmountB.divide(BYTES_PER_MEBIBYTE, 2, RoundingMode.HALF_UP);
	}

	private String calculateElapsedTime() {
		Duration duration = Duration.ofMillis(millisSinceStart);

		return String.format("%02dh %02dm %02ds", duration.toHours(), duration.toMinutesPart(),
				duration.toSecondsPart());
	}

	private BigDecimal toMiBpSec(BigDecimal amountOfDatainMiB) {
		try {
			double seconds = millisSinceStart / 1000D;

			return amountOfDatainMiB.divide(BigDecimal.valueOf(seconds), 2, RoundingMode.HALF_UP);
		} catch (Exception _) {
			return new BigDecimal("0");
		}
	}

	private void storeMigrateBinary() {
		storer.store(migrateInfo);
	}

	SpiderDependencyProvider onlyForTestGetDependencyProvider() {
		return dependencyProvider;
	}

	HttpHandlerFactory onlyForTestGetHttpHandlerFactory() {
		return httpHandlerFactory;
	}

	MigrateBinaryStorer onlyForTestGetMigrateBinaryStorer() {
		return storer;
	}

	MigrateBinaryInfo onlyForTestGetMigrateBinaryInfo() {
		return migrateInfo;
	}

	public TimeDifference onlyForTestGetTimeDifference() {
		return timeDifference;
	}
}