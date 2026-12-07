#include <cassert>
#include <string>

int main() {
    const char* p = "ab";
    assert((p + std::string("cd")) == "abcd");
    return 0;
}
