#include <cassert>
#include <string>

int main() {
    const char* p = "cd";
    assert((std::string("ab") + p) == "abcd");
    return 0;
}
