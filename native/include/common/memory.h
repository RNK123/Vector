#pragma once

#include <sys/mman.h>
#include <unistd.h>

#include <cstddef>
#include <cstdint>
#include <limits>

namespace vector::native {

/**
 * @brief Reports whether the pages spanning [addr, addr + len) are mapped.
 *
 * msync on an unmapped range fails with ENOMEM, which turns a read that would raise SIGSEGV into
 * an answer.
 */
inline bool IsMapped(uintptr_t addr, size_t len) {
    static const long page_signed = sysconf(_SC_PAGESIZE);
    if (page_signed <= 0 || len == 0) return false;
    const auto page = static_cast<size_t>(page_signed);
    if (addr > std::numeric_limits<uintptr_t>::max() - len) return false;
    const uintptr_t start = addr & ~(page - 1);
    const uintptr_t end = addr + len;
    if (end > std::numeric_limits<uintptr_t>::max() - (page - 1)) return false;
    const size_t span = ((end - start) + page - 1) & ~(page - 1);
    return msync(reinterpret_cast<void *>(start), span, MS_ASYNC) == 0;
}

}  // namespace vector::native
