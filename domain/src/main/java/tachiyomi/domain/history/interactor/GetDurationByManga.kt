package tachiyomi.domain.history.interactor

import tachiyomi.domain.history.repository.HistoryRepository

class GetDurationByManga(
    private val historyRepository: HistoryRepository,
) {

    suspend fun await(): Map<Long, Long> {
        return historyRepository.getDurationByManga()
    }
}
