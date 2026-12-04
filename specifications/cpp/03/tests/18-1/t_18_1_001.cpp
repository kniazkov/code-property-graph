#include <cassert>
#include <new>
#include <typeinfo>

int main() {
    int* p = new int(1);
    assert(*p == 1);
    assert(typeid(*p) == typeid(int));
    delete p;
    return 0;
}
