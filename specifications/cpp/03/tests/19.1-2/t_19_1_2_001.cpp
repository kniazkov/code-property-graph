#include <cassert>
#include <stdexcept>

int main() {
    try {
        throw std::logic_error("bad");
    } catch (const std::logic_error&) {
        assert(true);
    }
    return 0;
}
