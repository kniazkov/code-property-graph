#include <cassert>
#include <cstring>

int main() {
    std::size_t (*p)(const char*) = &std::strlen;
    assert(p("x") == 1);
    return 0;
}
