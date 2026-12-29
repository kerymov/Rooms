package com.kerymov.data_common_speedcubing.mappers

import com.kerymov.data_common_speedcubing.models.ResultDto
import com.kerymov.data_common_speedcubing.models.ScrambleDto
import com.kerymov.data_common_speedcubing.models.SolveDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Penalty
import com.kerymov.domain_common_speedcubing.models.Result
import com.kerymov.domain_common_speedcubing.models.Scramble
import com.kerymov.domain_common_speedcubing.models.Solve

fun SolveDto.mapToDomainModel(): Solve {
    return Solve(
        solveNumber = this.solveNumber,
        scramble = Scramble(
            scramble = this.scramble,
            imageSvg = this.imageSvg
        ),
        results = this.results.map { it.mapToDomainModel() }
    )
}

fun Solve.mapToDto(): SolveDto {
    return SolveDto(
        solveNumber = this.solveNumber,
        scramble = this.scramble.scramble,
        imageSvg = this.scramble.imageSvg,
        results = this.results.map { it.mapToDto() }
    )
}

fun ScrambleDto.mapToDomainModel(): Scramble {
    return Scramble(
        scramble = this.scramble,
        imageSvg = this.imageSvg
    )
}

fun Scramble.mapToDto(): ScrambleDto {
    return ScrambleDto(
        scramble = this.scramble,
        imageSvg = this.imageSvg
    )
}

fun ResultDto.mapToDomainModel(): Result {
    return Result(
        userUid = this.userUid,
        userName = this.userName,
        time = this.time,
        penalty = this.penalty.mapToPenaltyDomainModel()
    )
}

fun Result.mapToDto(): ResultDto {
    return ResultDto(
        userUid = this.userUid,
        userName = this.userName,
        time = this.time,
        penalty = this.penalty.mapToDto()
    )
}

fun Penalty.mapToDto(): Int {
    return when (this) {
        Penalty.NO_PENALTY -> 0
        Penalty.PLUS_TWO -> 1
        Penalty.DNF -> 2
    }
}

fun Int.mapToPenaltyDomainModel(): Penalty {
    return when (this) {
        0 -> Penalty.NO_PENALTY
        1 -> Penalty.PLUS_TWO
        else -> Penalty.DNF
    }
}
