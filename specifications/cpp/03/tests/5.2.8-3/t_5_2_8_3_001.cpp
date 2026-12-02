#include <cassert>
#include <typeinfo>

int main() {
    int value = 0;
    assert(typeid(value) == typeid(int));
    assert(typeid(++value) == typeid(int));
    assert(value == 0);
    return 0;
}
