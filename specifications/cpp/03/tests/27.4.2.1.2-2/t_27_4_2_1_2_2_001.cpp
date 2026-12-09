#include <ios>

int main() {
    std::ios_base::fmtflags a = std::ios_base::adjustfield;
    std::ios_base::fmtflags b = std::ios_base::basefield;
    std::ios_base::fmtflags c = std::ios_base::floatfield;
    return (a != 0 && b != 0 && c != 0) ? 0 : 1;
}
