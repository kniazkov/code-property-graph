#include <cassert>
#include <exception>

int main() {
    try {
        throw std::bad_exception();
    } catch (const std::bad_exception&) {
        assert(true);
    }
    return 0;
}
