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
import java.util.List;

import se.uu.ub.cora.alvin.batch.BatchRunner;
import se.uu.ub.cora.data.DataGroup;
import se.uu.ub.cora.data.DataRecord;
import se.uu.ub.cora.data.DataRecordGroup;
import se.uu.ub.cora.data.DataRecordLink;
import se.uu.ub.cora.httphandler.HttpHandler;
import se.uu.ub.cora.httphandler.HttpHandlerFactory;
import se.uu.ub.cora.spider.binary.Uploader;
import se.uu.ub.cora.spider.dependency.SpiderDependencyProvider;
import se.uu.ub.cora.spider.dependency.SpiderInstanceProvider;
import se.uu.ub.cora.storage.RecordStorage;

public class MigrateBinaryRunner implements BatchRunner, Runnable {

	private static final BigDecimal BYTES_PER_MEBIBYTE = new BigDecimal("1048576");
	private SpiderDependencyProvider dependencyProvider;
	private MigrateBinaryInfo migrateInfo;
	private RecordStorage recordStorage;
	private MigrateBinaryStorer storer;
	private HttpHandlerFactory httpHandlerFactory;
	private int amountSizeForRecord = 0;
	private TimeDifference timeDifference;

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

		migrateInfo.amountOfMigratedData = convertBytestoMiB(amountSizeForRecord);
		migrateInfo.mbSec = toMiBpSec(migrateInfo.amountOfMigratedData);
		migrateInfo.numberOfProcessedRecords++;
		storeMigrateBinary();
	}

	private void tryToMigrateBinariesFromRecordId(String recordId) {
		List<DataGroup> fileGroups = getFileGroupsForRecordIdFromStorage(recordId);
		for (DataGroup fileGroup : fileGroups) {
			migrateBinariesForFileGroup(fileGroup);
		}
	}

	private List<DataGroup> getFileGroupsForRecordIdFromStorage(String recordId) {
		DataRecordGroup dataRecordGroup = recordStorage.read("alvin-record", recordId);
		DataGroup fileSection = dataRecordGroup.getFirstGroupWithNameInData("fileSection");
		return fileSection.getAllGroupsWithNameInData("fileGroup");
	}

	private void migrateBinariesForFileGroup(DataGroup fileGroup) {
		List<DataGroup> files = fileGroup.getAllGroupsWithNameInData("file");
		for (DataGroup file : files) {
			amountSizeForRecord += migrateBinaryForFile(file);
		}
	}

	private int migrateBinaryForFile(DataGroup file) {
		String binaryId = getBinaryId(file);
		InputStream responseBinary = getInputstreamForBinaryFromInfoInFileGroup(binaryId);

		DataRecord binaryDR = uploadBinary(binaryId, responseBinary);

		migrateInfo.numberOfMigratedBinaries++;
		DataRecordGroup binaryRG = binaryDR.getDataRecordGroup();
		DataGroup masterG = binaryRG.getFirstGroupWithNameInData("master");
		String fileSizeBinary = masterG.getFirstAtomicValueWithNameInData("fileSize");
		return Integer.valueOf(fileSizeBinary);
	}

	private String getBinaryId(DataGroup file) {
		DataRecordLink fileLocation = file.getFirstChildOfTypeAndName(DataRecordLink.class,
				"fileLocation");
		return fileLocation.getLinkedRecordId();
	}

	private InputStream getInputstreamForBinaryFromInfoInFileGroup(String binaryId) {
		String url = constructBinaryUrlFromUrlTemplateAndFile(binaryId);
		HttpHandler httpHandler = httpHandlerFactory.factor(url);
		return httpHandler.getResponseBinary();
	}

	private String constructBinaryUrlFromUrlTemplateAndFile(String binaryId) {
		String extractedId = binaryId.replaceAll("alvin-record_(.+)-(.+)", "$1");
		String fileName = binaryId.replaceAll("alvin-record_(.+)-(.+)", "$2");
		String url = migrateInfo.binaryUrlTemplate.replaceFirst("#RECORDID#", extractedId);
		url = url.replaceFirst("#BINARYID#", fileName);
		return url;
	}

	private DataRecord uploadBinary(String binaryId, InputStream responseBinary) {
		Uploader uploader = SpiderInstanceProvider.getUploader();
		return uploader.internalUpload(migrateInfo.userId, "binary", binaryId, responseBinary,
				"master");
	}

	private BigDecimal convertBytestoMiB(int amountSizeForRecord) {
		BigDecimal binaryAmountB = new BigDecimal(amountSizeForRecord);
		return binaryAmountB.divide(BYTES_PER_MEBIBYTE, 2, RoundingMode.HALF_UP);
	}

	private BigDecimal toMiBpSec(BigDecimal amountOfDatainMiB) {
		long millis = timeDifference.getMillisSinceStart();
		double seconds = millis / 1000D;
		return amountOfDatainMiB.divide(BigDecimal.valueOf(seconds), 2, RoundingMode.HALF_UP);
	}
	// DataRecordGroup dataRecordGroup = recordStorage.read("", "2");
	// räv+vill du läsa
	// List<String> urls = List.of(
	// "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:95599/ATTACHMENT-0001",
	// "https://www.alvin-portal.org/alvin/attachment/download/alvin-record:631044/ATTACHMENT-0001");
	// int i = 6;
	// for (String url : urls) {
	// HttpHandler httpHandler = httpHandlerFactory.factor(url);
	// InputStream responseBinary = httpHandler.getResponseBinary();
	//
	// Uploader uploader = SpiderInstanceProvider.getUploader();
	//
	// DataRecord binaryDR = uploader.uploadSpike(migrateInfo.userId, "binary",
	// String.valueOf(i), responseBinary, "master");
	//
	// migrateInfo.numberOfProcessedRecords++;
	// migrateInfo.numberOfMigratedBinaries++;
	//
	// DataRecordGroup binaryRG = binaryDR.getDataRecordGroup();
	// DataGroup masterG = binaryRG.getFirstGroupWithNameInData("master");
	//
	// String fileSizeS = masterG.getFirstAtomicValueWithNameInData("fileSize");
	// BigDecimal binaryAmountB = new BigDecimal(fileSizeS);
	// BigDecimal binaryAmountMB = binaryAmountB.divide(new BigDecimal("1048576"), 2,
	// RoundingMode.HALF_UP);
	// migrateInfo.amountOfMigratedData = migrateInfo.amountOfMigratedData.add(binaryAmountMB);
	// Instant end = Instant.now();
	// long seconds = ChronoUnit.SECONDS.between(start, end);
	//
	// BigDecimal mbSec = binaryAmountMB.divide(new BigDecimal(seconds), 2,
	// RoundingMode.HALF_UP);
	// migrateInfo.mbSec = mbSec;
	// i++;
	// }
	// migrateInfo.status = "finished";
	// storeMigrateBinary();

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