#include <cassert>
#include <cstddef>

int main() {
    ::std::size_t a = 1;
    ::size_t b = a;
    assert(a == b);
    return 0;
}
