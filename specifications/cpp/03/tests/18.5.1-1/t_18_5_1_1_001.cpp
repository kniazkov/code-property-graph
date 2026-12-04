#include <cassert>
#include <typeinfo>

int main() {
    const std::type_info& t = typeid(int);
    assert(t == typeid(int));
    return 0;
}
