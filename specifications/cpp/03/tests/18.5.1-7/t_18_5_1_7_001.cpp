#include <cassert>
#include <typeinfo>

int main() {
    assert(typeid(int).name() != 0);
    return 0;
}
