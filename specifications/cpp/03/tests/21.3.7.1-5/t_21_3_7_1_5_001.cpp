#include <cassert>
#include <string>

int main() {
    assert((std::string("ab") + "cd") == "abcd");
    return 0;
}
