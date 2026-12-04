#include <cassert>
#include <cstdlib>

int main() {
    void (*a)() = &std::abort;
    assert(a != 0);
    return 0;
}
