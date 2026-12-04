#include <cassert>
#include <typeinfo>

int main() {
    assert(!typeid(int).before(typeid(int)));
    return 0;
}
