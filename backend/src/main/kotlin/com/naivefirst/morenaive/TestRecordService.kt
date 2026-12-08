package com.naivefirst.morenaive

import com.naivefirst.morenaive.common.NotFoundException
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class TestRecordService(private val records: TestRecordRepository) {
    @Transactional
    fun create(value: String): TestRecord = records.save(TestRecord(value))

    @Transactional(readOnly = true)
    fun list(): List<TestRecord> = records.findAll(Sort.by("id"))

    @Transactional(readOnly = true)
    fun get(id: Long): TestRecord = records.findById(id).orElseThrow { TestRecordNotFoundException() }

    @Transactional
    fun update(id: Long, value: String): TestRecord {
        val record = get(id)
        record.value = value
        return record
    }

    @Transactional
    fun delete(id: Long) {
        records.delete(get(id))
    }
}

class TestRecordNotFoundException : NotFoundException("Test record not found")
