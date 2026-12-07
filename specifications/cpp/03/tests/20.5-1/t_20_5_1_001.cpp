#include <cassert>
#include <ctime>

int main() {
    std::time_t t = std::time(0);
    assert(t != static_cast<std::time_t>(-1));
    return 0;
}
