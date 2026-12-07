#include <cassert>
#include <ctime>

int main() {
    std::clock_t c = std::clock();
    assert(c != static_cast<std::clock_t>(-1));
    return 0;
}
