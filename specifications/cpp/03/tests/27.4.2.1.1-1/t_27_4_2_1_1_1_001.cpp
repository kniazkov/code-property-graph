#include <ios>
#include <string>

int main() {
    try {
        throw std::ios_base::failure("boom");
    } catch (const std::exception& e) {
        return (e.what() != 0) ? 0 : 1;
    }
    return 1;
}
