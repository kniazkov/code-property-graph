#include <sstream>

int main() {
    std::istringstream is("ab\ncd");
    std::stringbuf sb;
    is.get(sb);
    return (sb.str() == "ab") ? 0 : 1;
}
