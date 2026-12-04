#include <cassert>
#include <exception>

int main() {
    std::exception a;
    std::exception b(a);
    a = b;
    assert(true);
    return 0;
}
