#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s += "cd";
    assert(s == "abcd");
    return 0;
}
