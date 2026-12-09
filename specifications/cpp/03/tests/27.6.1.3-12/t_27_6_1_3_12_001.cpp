#include <sstream>

int main() {
    std::istringstream is("ab,cd");
    std::stringbuf sb;
    is.get(sb, ',');
    return (sb.str() == "ab") ? 0 : 1;
}
