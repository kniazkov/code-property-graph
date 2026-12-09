#include <sstream>

int main() {
    std::istringstream is("abc");
    is.get();
    std::streamsize a = is.gcount();
    std::streamsize b = is.gcount();
    return (a == b && a == 1) ? 0 : 1;
}
