#include <cassert>
#include <cstdlib>

int main() {
    assert(EXIT_SUCCESS == 0);
    void (*a)() = &std::abort;
    assert(a != 0);
    return 0;
}
