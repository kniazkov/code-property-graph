#include <cassert>
#include <stdexcept>

int main() {
    try {
        throw std::runtime_error("x");
    } catch (const std::exception&) {
        assert(true);
    }
    return 0;
}
