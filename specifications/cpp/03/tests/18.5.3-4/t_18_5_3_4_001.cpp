#include <cassert>
#include <typeinfo>

int main() {
    std::bad_typeid a;
    std::bad_typeid b(a);
    a = b;
    assert(true);
    return 0;
}
