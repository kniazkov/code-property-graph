#include <cassert>
#include <exception>

int main() {
    void (*t)() = &std::terminate;
    assert(t != 0);
    return 0;
}
