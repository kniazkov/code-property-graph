#include <cstring>
#include <sstream>

int main() {
    std::istringstream is("ab\ncd");
    char buf[8];
    is.getline(buf, 8);
    return (std::strcmp(buf, "ab") == 0) ? 0 : 1;
}
