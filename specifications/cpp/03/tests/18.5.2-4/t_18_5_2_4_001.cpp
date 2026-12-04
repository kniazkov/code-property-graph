#include <cassert>
#include <typeinfo>

int main() {
    std::bad_cast a;
    std::bad_cast b(a);
    a = b;
    assert(true);
    return 0;
}
