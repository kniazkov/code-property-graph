#include <cassert>
#include <cstddef>
#include <memory>

int main() {
    std::pair<int*, std::ptrdiff_t> p = std::get_temporary_buffer<int>(2);
    assert(p.first != 0);
    std::return_temporary_buffer(p.first);
    assert(true);
    return 0;
}
