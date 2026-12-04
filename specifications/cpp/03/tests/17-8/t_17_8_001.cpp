#include <cassert>
#include <cstring>
#include <cstdlib>

int main() {
    assert(std::strlen("abc") == 3);
    assert(std::abs(-4) == 4);
    return 0;
}
