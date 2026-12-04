#include <cassert>
#include <typeinfo>

int main() {
    try {
        throw std::bad_typeid();
    } catch (const std::bad_typeid&) {
        assert(true);
    }
    return 0;
}
