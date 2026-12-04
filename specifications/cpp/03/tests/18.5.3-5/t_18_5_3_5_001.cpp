#include <cassert>
#include <typeinfo>

int main() {
    std::bad_typeid e;
    assert(e.what() != 0);
    return 0;
}
