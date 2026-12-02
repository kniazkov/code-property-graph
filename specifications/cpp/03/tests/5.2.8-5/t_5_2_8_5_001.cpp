#include <cassert>
#include <typeinfo>

int main() {
    const int value = 0;
    assert(typeid(value) == typeid(int));
    assert(typeid(const int) == typeid(int));
    return 0;
}
