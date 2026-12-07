#include <cassert>
#include <string>

int main() {
    std::string s;
    std::string t("xxcdyy");
    s.assign(t, 2, 2);
    assert(s == "cd");
    return 0;
}
