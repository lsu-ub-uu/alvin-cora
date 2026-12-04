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

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import se.uu.ub.cora.alvin.batch.BatchRunner;
import se.uu.ub.cora.bookkeeper.recordtype.RecordTypeHandler;
import se.uu.ub.cora.bookkeeper.termcollector.DataGroupTermCollector;
import se.uu.ub.cora.data.DataGroup;
import se.uu.ub.cora.data.DataRecord;
import se.uu.ub.cora.data.DataRecordGroup;
import se.uu.ub.cora.data.DataRecordLink;
import se.uu.ub.cora.httphandler.HttpHandler;
import se.uu.ub.cora.httphandler.HttpHandlerFactory;
import se.uu.ub.cora.search.RecordIndexer;
import se.uu.ub.cora.spider.binary.Uploader;
import se.uu.ub.cora.spider.dependency.SpiderDependencyProvider;
import se.uu.ub.cora.spider.dependency.SpiderInstanceProvider;
import se.uu.ub.cora.storage.RecordStorage;
import se.uu.ub.cora.storage.StorageReadResult;

public class MigrateBinaryRunner implements BatchRunner, Runnable {

	private static final long FROM_NUMBER = 1;
	private static final long TO_NUMBER = 1000;
	private long from = FROM_NUMBER;
	private long to = TO_NUMBER;
	private SpiderDependencyProvider dependencyProvider;
	private MigrateBinaryInfo migrateInfo;
	private RecordStorage recordStorage;
	private RecordTypeHandler recordTypeHandler;
	private DataGroupTermCollector termCollector;
	private RecordIndexer recordIndexer;
	private MigrateBinaryStorer storer;
	private List<Error> errors = new ArrayList<>();
	private long numberRequestedFromListing = 0;
	private HttpHandlerFactory httpHandlerFactory;

	public MigrateBinaryRunner(SpiderDependencyProvider dependencyProvider,
			MigrateBinaryStorer storer, HttpHandlerFactory httpHandlerFactory,
			MigrateBinaryInfo migrateInfo) {
		this.dependencyProvider = dependencyProvider;
		this.storer = storer;
		this.httpHandlerFactory = httpHandlerFactory;
		this.migrateInfo = migrateInfo;
	}

	@Override
	public void run() {
		Instant start = Instant.now();
		recordStorage = dependencyProvider.getRecordStorage();

		for (String recordId : migrateInfo.recordIds) {
			migrateBinariesFromRecordId(recordId);
		}
	}

	private void migrateBinariesFromRecordId(String recordId) {
		int amountSizeForRecord = 0;
		try {
			amountSizeForRecord += tryToMigrateBinariesFromRecordId(recordId);
		} catch (Exception e) {
			Error error = new Error(recordId, e.getMessage());
			migrateInfo.errors.add(error);
		}
		BigDecimal totalSizeOfBinariesInMB = convertBtoMB(amountSizeForRecord);
		migrateInfo.amountOfMigratedData = migrateInfo.amountOfMigratedData
				.add(totalSizeOfBinariesInMB);
		migrateInfo.numberOfProcessedRecords++;
		storeMigrateBinary();
	}

	private int tryToMigrateBinariesFromRecordId(String recordId) {
		List<DataGroup> fileGroups = getFileGroupsForRecordIdFromStorage(recordId);
		int amountSizeForRecord = 0;
		for (DataGroup fileGroup : fileGroups) {
			amountSizeForRecord += migrateBinariesForFileGroup(fileGroup);
		}
		return amountSizeForRecord;
	}

	private List<DataGroup> getFileGroupsForRecordIdFromStorage(String recordId) {
		DataRecordGroup dataRecordGroup = recordStorage.read("alvin-record", recordId);
		DataGroup fileSection = dataRecordGroup.getFirstGroupWithNameInData("fileSection");
		return fileSection.getAllGroupsWithNameInData("fileGroup");
	}

	private int migrateBinariesForFileGroup(DataGroup fileGroup) {
		List<DataGroup> files = fileGroup.getAllGroupsWithNameInData("file");
		int amountSizeForRecord = 0;
		for (DataGroup file : files) {
			amountSizeForRecord += migrateBinaryForFile(file);
		}
		// BigDecimal totalSizeOfBinariesInMB = convertBtoMB(amountSizeForRecord);
		// migrateInfo.amountOfMigratedData = migrateInfo.amountOfMigratedData
		// .add(totalSizeOfBinariesInMB);
		return amountSizeForRecord;
	}

	private BigDecimal convertBtoMB(int amountSizeForRecord) {
		BigDecimal binaryAmountB = new BigDecimal(amountSizeForRecord);
		return binaryAmountB.divide(new BigDecimal("1048576"), 2, RoundingMode.HALF_UP);
	}

	private int migrateBinaryForFile(DataGroup file) {
		String binaryId = getBinaryId(file);
		String url = constructBinaryUrlFromUrlTemplateAndFile(binaryId);
		HttpHandler httpHandler = httpHandlerFactory.factor(url);
		InputStream responseBinary = httpHandler.getResponseBinary();
		Uploader uploader = SpiderInstanceProvider.getUploader();

		DataRecord binaryDR = uploader.internalUpload(migrateInfo.userId, "binary", binaryId,
				responseBinary, "master");

		// migrateInfo.numberOfProcessedRecords++;
		migrateInfo.numberOfMigratedBinaries++;
		//
		DataRecordGroup binaryRG = binaryDR.getDataRecordGroup();
		DataGroup masterG = binaryRG.getFirstGroupWithNameInData("master");
		//
		String fileSizeBinary = masterG.getFirstAtomicValueWithNameInData("fileSize");
		return Integer.valueOf(fileSizeBinary);
	}

	private String constructBinaryUrlFromUrlTemplateAndFile(String binaryId) {
		String extractedId = binaryId.replaceAll("alvin-record_(.+)-(.+)", "$1");
		String fileName = binaryId.replaceAll("alvin-record_(.+)-(.+)", "$2");
		String url = migrateInfo.binaryUrlTemplate.replaceFirst("#RECORDID#", extractedId);
		url = url.replaceFirst("#BINARYID#", fileName);
		return url;
	}

	private String getBinaryId(DataGroup file) {
		DataRecordLink fileLocation = file.getFirstChildOfTypeAndName(DataRecordLink.class,
				"fileLocation");
		String fileLocationLink = fileLocation.getLinkedRecordId();
		return fileLocationLink;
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
	private void setNeededDependenciesInClass() {
		recordStorage = dependencyProvider.getRecordStorage();
		// recordTypeHandler =
		// dependencyProvider.getRecordTypeHandler(migrateInfo.recordTypeToIndex);
		termCollector = dependencyProvider.getDataGroupTermCollector();
		recordIndexer = dependencyProvider.getRecordIndexer();
	}

	private void ensureNumberOfIndexedIsZero() {
		migrateInfo.numberOfProcessedRecords = 0;
	}

	private void readListAndIndexDataInBatches(String metadataId) {
		try {
			while (numberRequestedFromListing < migrateInfo.totalNumberToProcess) {
				indexOneBatch(metadataId);
			}
		} catch (Exception e) {
			Error error = new Error("MigrateBinaryRunner", e.getMessage());
			migrateInfo.errors.add(error);
			updateMigrateBinaryAsFinished();
		}
	}

	private void indexOneBatch(String metadataId) {
		possiblySetToNumToTotalNumberToIndex();
		// setFromAndToInFilter(from, to);
		// readListAndIndexData(metadataId);
		prepareNextIteration();
	}

	private void prepareNextIteration() {
		numberRequestedFromListing = to;
		from = to + FROM_NUMBER;
		to = to + TO_NUMBER;
		to = possiblySetToNoToTotalNumberOfRecords(to);
	}

	private void possiblySetToNumToTotalNumberToIndex() {
		if (migrateInfo.totalNumberToProcess < to) {
			to = migrateInfo.totalNumberToProcess;
		}
	}

	// private void setFromAndToInFilter(long from, long to) {
	// Filter filter = migrateInfo.filter;
	// filter.fromNo = from;
	// filter.toNo = to;
	// }

	// private void readListAndIndexData(String metadataId) {
	// StorageReadResult readResult = readList();
	// indexData(metadataId, readResult);
	// updateAndStoreMigrateBinary(readResult);
	// clearErrors();
	// }

	// private StorageReadResult readList() {
	// Filter filter = migrateInfo.filter;
	// return recordStorage.readList(migrateInfo.recordTypeToIndex, filter);
	// }

	// private void indexData(String metadataId, StorageReadResult readResult) {
	// for (DataRecordGroup dataRecordGroup : readResult.listOfDataRecordGroups) {
	// indexRecord(metadataId, dataRecordGroup);
	// }
	// }

	// private void indexRecord(String metadataId, DataRecordGroup dataRecordGroup) {
	// try {
	// tryToIndexData(metadataId, dataRecordGroup);
	// } catch (Exception e) {
	// String recordId = dataRecordGroup.getId();
	// Error error = new Error(recordId, e.getMessage());
	// errors.add(error);
	// }
	// }

	// private void tryToIndexData(String metadataId, DataRecordGroup dataRecordGroup) {
	// CollectTerms collectedTerms = termCollector.collectTerms(metadataId, dataRecordGroup);
	// String recordId = dataRecordGroup.getId();
	// String recordType = dataRecordGroup.getType();
	// recordIndexer.indexDataWithoutExplicitCommit(recordType, recordId,
	// collectedTerms.indexTerms, dataRecordGroup);
	// }

	private void updateAndStoreMigrateBinary(StorageReadResult readResult) {
		migrateInfo.errors.addAll(errors);
		increaseNumOfIndexedInMigrateBinary(readResult);
		storeMigrateBinary();
	}

	private void increaseNumOfIndexedInMigrateBinary(StorageReadResult readResult) {
		int numberOfRecordsSentToIndex = readResult.listOfDataRecordGroups.size();
		migrateInfo.numberOfProcessedRecords += numberOfRecordsSentToIndex;
	}

	private void storeMigrateBinary() {
		storer.store(migrateInfo);
	}

	private void clearErrors() {
		migrateInfo.errors.clear();
		errors.clear();
	}

	private long possiblySetToNoToTotalNumberOfRecords(long to) {
		if (to > migrateInfo.totalNumberToProcess) {
			to = migrateInfo.totalNumberToProcess;
		}
		return to;
	}

	private void updateMigrateBinaryAsFinished() {
		migrateInfo.status = "finished";
		storeMigrateBinary();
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
}