package gr.energy.billform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PageImageTest {

    @Test
    void bytesCannotBeChangedFromOutside() {
        byte[] original = {1, 2, 3};
        PageImage page = new PageImage(1, ImageFormat.PNG, original, 10, 10);

        original[0] = 9;
        page.bytes()[1] = 9;

        assertThat(page.bytes()).containsExactly(1, 2, 3);
    }

    @Test
    void pagesWithTheSameContentAreEqual() {
        PageImage first = new PageImage(1, ImageFormat.PNG, new byte[] {1, 2, 3}, 10, 10);
        PageImage second = new PageImage(1, ImageFormat.PNG, new byte[] {1, 2, 3}, 10, 10);

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
        assertThat(first).isNotEqualTo(new PageImage(1, ImageFormat.PNG, new byte[] {1, 2, 4}, 10, 10));
    }

    @Test
    void toStringShowsSizeNotContent() {
        PageImage page = new PageImage(2, ImageFormat.JPEG, new byte[] {1, 2, 3}, 800, 600);

        assertThat(page).hasToString("PageImage[page=2, format=JPEG, 800x600, 3 bytes]");
    }
}
