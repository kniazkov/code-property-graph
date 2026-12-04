#include <cassert>
#include <cstring>

int main() {
    std::size_t (*p)(const char*) = &std::strlen;
    assert(p("ab") == 2);
    return 0;
}
