#include <cassert>
#include <exception>

int main() {
    std::bad_exception a;
    std::bad_exception b(a);
    a = b;
    assert(true);
    return 0;
}
