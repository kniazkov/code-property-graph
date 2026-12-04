#include <cassert>
#include <exception>

int main() {
    void (*u)() = &std::unexpected;
    assert(u != 0);
    return 0;
}
