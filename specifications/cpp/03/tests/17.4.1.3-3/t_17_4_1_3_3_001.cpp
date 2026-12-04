#include <cassert>
#include <cstdlib>

int main() {
    void (*a)() = &std::abort;
    void (*e)(int) = &std::exit;
    int (*at)(void (*)()) = &std::atexit;
    assert(a != 0);
    assert(e != 0);
    assert(at != 0);
    return 0;
}
