#include <cassert>
#include <string>

int main() {
    const char* p = "cd";
    assert(std::string("ab") != p);
    return 0;
}
