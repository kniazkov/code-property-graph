#include <cassert>
#include <typeinfo>

int main() {
    bool b = typeid(int).before(typeid(double));
    (void)b;
    assert(true);
    return 0;
}
