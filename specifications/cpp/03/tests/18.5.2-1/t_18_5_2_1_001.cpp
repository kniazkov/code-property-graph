#include <cassert>
#include <typeinfo>

int main() {
    try {
        throw std::bad_cast();
    } catch (const std::bad_cast&) {
        assert(true);
    }
    return 0;
}
