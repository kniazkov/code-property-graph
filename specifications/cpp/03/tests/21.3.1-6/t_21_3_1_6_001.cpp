#include <cassert>
#include <string>

int main() {
    std::string s("abc", 2);
    assert(s == "ab");
    return 0;
}
