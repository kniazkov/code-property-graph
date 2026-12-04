#include <cassert>
#include <exception>

int main() {
    std::bad_exception b;
    (void)b;
    assert(true);
    return 0;
}
