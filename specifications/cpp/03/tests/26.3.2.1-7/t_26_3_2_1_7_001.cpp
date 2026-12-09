#include <valarray>

int main() {
    {
        std::valarray<int> a(3);
        a[0] = 1;
    }
    return 0;
}
