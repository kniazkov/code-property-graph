#include <cassert>
#include <cstddef>
#include <memory>

int main() {
    std::pair<int*, std::ptrdiff_t> p = std::get_temporary_buffer<int>(4);
    assert(p.first != 0);
    assert(p.second >= 1);
    std::return_temporary_buffer(p.first);
    return 0;
}
