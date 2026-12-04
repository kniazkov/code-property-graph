#include <cassert>
#include <typeinfo>

int main() {
    assert(!(typeid(int) != typeid(int)));
    assert(typeid(int) != typeid(double));
    return 0;
}
