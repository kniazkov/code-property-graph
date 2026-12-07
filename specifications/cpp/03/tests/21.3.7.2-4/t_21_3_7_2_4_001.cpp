#include <cassert>
#include <string>

int main() {
    const char* p = "ab";
    assert(p == std::string("ab"));
    return 0;
}
